package com.maek0s.saveideas.application

import com.maek0s.saveideas.application.sync.RemovalLog
import com.maek0s.saveideas.application.sync.SyncKey
import com.maek0s.saveideas.application.sync.syncKeys
import com.maek0s.saveideas.domain.Appearance
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.ProjectStyle
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.categoryName
import com.maek0s.saveideas.domain.completed
import com.maek0s.saveideas.domain.completedIfTested
import com.maek0s.saveideas.domain.projectName
import com.maek0s.saveideas.domain.remindersFiredElsewhere
import com.maek0s.saveideas.domain.sectionTitle
import com.maek0s.saveideas.domain.titleKey
import com.maek0s.saveideas.domain.withNumberedTitles
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

interface IdeaRepository {
    suspend fun load(): NotebookContents
    suspend fun replace(contents: NotebookContents)
}

/** The notebook after saving an editor and [idea], the one the editor goes on with: it may be a copy. */
data class SavedIdea(val contents: NotebookContents, val idea: Idea)

/** What a synchronization starts from; [removed] are the items the user, or a merge, took out of [contents]. */
internal class SyncableNotebook(val contents: NotebookContents, val removed: Set<SyncKey>)

@OptIn(ExperimentalUuidApi::class)
class IdeaNotebook(
    private val repository: IdeaRepository,
    /** Needed to synchronize deletions; null when the app does not synchronize. */
    private val removals: RemovalLog? = null,
    /**
     * Receives the ideas, as they were, whose reminder was due here when a synchronization took it away: another
     * device has already shown it, but this one has not.
     */
    private val onDeliveredElsewhere: suspend (List<Idea>) -> Unit = {},
    private val timestamp: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val lock = Mutex()
    private val savedContents = MutableStateFlow<NotebookContents?>(null)
    val contents = savedContents.asStateFlow()

    suspend fun load(): NotebookContents = lock.withLock {
        repository.load().also { savedContents.value = it }
    }

    /**
     * Stores [draft] as a new idea or, with [id], in that one. [opened] is the idea as the editor showed it: what
     * changed in the notebook since then is kept, a text changed in both places goes to a copy, and an idea that
     * was deleted comes back. Without [opened] the draft overwrites the idea. A title that is taken gets a number.
     */
    suspend fun save(draft: IdeaDraft, id: String?, opened: Idea? = null): SavedIdea {
        require(draft.title.isNotBlank()) { "El título es obligatorio." }
        lateinit var saved: Idea
        val contents = update { contents ->
            val now = timestamp()
            val known = draft.withKnownReferences(contents)
            fun NotebookContents.numbering(ideas: List<Idea>, retitled: Boolean) =
                copy(ideas = withNumberedTitles(ideas, saved.id, retitled))
            if (id == null) {
                saved = Idea(
                    id = Uuid.random().toString(),
                    title = known.title.trim(),
                    details = known.details.trim(),
                    favorite = false,
                    createdAt = now,
                    updatedAt = now,
                    categoryIds = known.categoryIds,
                    projectId = known.projectId,
                    remindAt = known.remindAt?.takeIf { it > now },
                    unfinished = known.unfinished,
                )
                return@update contents.numbering(contents.ideas + saved, retitled = true)
            }
            val before = opened?.withKnownReferences(contents)
            val stored = contents.ideas.find { it.id == id }
            // Deleted since it was opened: a reminder whose time has passed may have fired before that.
            val current = stored ?: checkNotNull(before).run { copy(remindAt = remindAt?.takeIf { it > now }) }
            val merge = mergeDraft(before ?: current, known, current, now) { Uuid.random().toString() }
            saved = merge.copy ?: merge.idea
            val ideas = if (stored == null) contents.ideas + merge.idea
            else contents.ideas.map { if (it.id == id) merge.idea else it }
            // A copy already has a title of its own.
            if (merge.copy != null) contents.copy(ideas = ideas + merge.copy)
            else contents.numbering(ideas, retitled = titleKey(known.title) != titleKey((before ?: current).title))
        }
        return SavedIdea(contents, contents.ideas.first { it.id == saved.id })
    }

    /**
     * Applies what arrived from another device; nothing is written when [change] changes nothing. An item of
     * [arriving], new for this device, that is not in the result counts as removed.
     */
    internal suspend fun applySync(
        arriving: Set<SyncKey> = emptySet(),
        change: (NotebookContents) -> NotebookContents,
    ): NotebookContents {
        var before = NotebookContents()
        val after = updateIfChanged(arriving) { stored -> change(stored.also { before = it }) }
        val fired = remindersFiredElsewhere(before.ideas, after.ideas, timestamp())
        if (fired.isNotEmpty()) runUnattended { onDeliveredElsewhere(fired) }
        return after
    }

    /** The notebook as it is stored now and what was removed from it. */
    internal suspend fun readForSync(): SyncableNotebook = lock.withLock {
        val contents = repository.load().also { savedContents.value = it }
        SyncableNotebook(contents, loadRemovals() - contents.syncKeys())
    }

    /** Forgets the removals of items that exist again or that no other device has, because they are not in [live]. */
    internal suspend fun forgetRemovalsExcept(live: Set<SyncKey>) = lock.withLock {
        val removed = loadRemovals()
        val needed = (removed intersect live) - repository.load().syncKeys()
        if (needed != removed) saveRemovals(needed)
    }

    /** Marks the reminders of [ids] as delivered; ideas that no longer exist are ignored. */
    suspend fun completeReminders(ids: Collection<String>): NotebookContents = update { contents ->
        contents.copy(ideas = contents.ideas.map { if (it.id in ids) it.copy(remindAt = null) else it })
    }

    /**
     * Sets the idea apart as done and drops its reminder, without counting it as an edit; an idea that is
     * already completed or no longer exists is left as it is.
     */
    suspend fun complete(id: String): NotebookContents = update { contents ->
        val completion = IdeaCompletion(timestamp())
        contents.copy(
            ideas = contents.ideas.map {
                if (it.id == id && it.completion == null) it.completed(completion) else it
            },
        )
    }

    /**
     * Brings the sent ideas up to date with all their [proposals], without counting it as an edit: one whose changes
     * were accepted is completed, unless the user still has something to try. Nothing is written when no idea changes.
     */
    suspend fun followProposals(proposals: List<Proposal>): NotebookContents = updateIfChanged { contents ->
        val proposalsByIdea = proposals.groupBy(Proposal::ideaId)
        val now = timestamp()
        contents.copy(ideas = contents.ideas.map { it.following(proposalsByIdea[it.id].orEmpty(), now) })
    }

    /**
     * Marks as [done], or not, what the user had to try, without counting it as an edit; the last one completes the
     * idea. Nothing changes if it is no longer waiting for that.
     */
    suspend fun setManualCheck(id: String, text: String, done: Boolean): NotebookContents = updateIfChanged { contents ->
        contents.copy(ideas = contents.ideas.map { idea ->
            val progress = idea.progress
            if (idea.id != id || progress?.stage != DevelopmentStage.Testing) return@map idea
            val checks = progress.checks.map { if (it.text == text) it.copy(done = done) else it }
            idea.copy(progress = progress.copy(checks = checks)).completedIfTested(timestamp())
        })
    }

    /** Takes a completed idea back, without counting it as an edit; other ideas are left as they are. */
    suspend fun reopen(id: String): NotebookContents = update { contents ->
        val now = timestamp()
        contents.copy(
            ideas = contents.ideas.map { idea ->
                val completion = idea.completion
                // Never before the completion, or the proposal that completed the idea would complete it again.
                if (idea.id == id && completion != null) {
                    idea.copy(completion = null, reopenedAt = maxOf(now, completion.completedAt))
                } else idea
            },
        )
    }

    /** Keeps where the idea was sent without counting it as an edit; ideas that no longer exist are ignored. */
    suspend fun recordSubmission(id: String, conversationUrl: String): NotebookContents = update { contents ->
        val submission = IdeaSubmission(conversationUrl, timestamp())
        contents.copy(
            ideas = contents.ideas.map {
                if (it.id == id) it.copy(submission = submission, unconfirmedSendAt = null, progress = null) else it
            },
        )
    }

    /**
     * Keeps when a send with no known result started, or forgets it with null, without counting it as an edit;
     * ideas that no longer exist are ignored.
     */
    suspend fun setUnconfirmedSend(id: String, startedAt: Long? = timestamp()): NotebookContents = update { contents ->
        contents.copy(ideas = contents.ideas.map { if (it.id == id) it.copy(unconfirmedSendAt = startedAt) else it })
    }

    /**
     * Changes what surrounds the text of an idea: its categories, project, reminder and state. It does not count as
     * an edit. A completed idea has neither reminder nor state, so those stay as they are.
     */
    internal suspend fun arrange(id: String, change: (Idea) -> Idea): NotebookContents = updateIfChanged { contents ->
        contents.copy(
            ideas = contents.ideas.map { idea ->
                if (idea.id != id) return@map idea
                val changed = change(idea).withKnownReferences(contents)
                val arranged = idea.copy(categoryIds = changed.categoryIds, projectId = changed.projectId)
                if (idea.completion != null) arranged
                else arranged.copy(remindAt = changed.remindAt, unfinished = changed.unfinished)
            },
        )
    }

    suspend fun setDefaultReminder(preset: ReminderPreset): NotebookContents = update { contents ->
        contents.copy(settings = contents.settings.copy(defaultReminder = preset))
    }

    suspend fun setAppearance(appearance: Appearance): NotebookContents = update { contents ->
        contents.copy(settings = contents.settings.copy(appearance = appearance))
    }

    suspend fun addSectionTitle(input: String): NotebookContents = updateSectionTitles { it + sectionTitle(input, it) }

    suspend fun renameSectionTitle(title: String, input: String): NotebookContents = updateSectionTitles { titles ->
        val name = sectionTitle(input, titles - title)
        titles.map { if (it == title) name else it }
    }

    suspend fun removeSectionTitle(title: String): NotebookContents = updateSectionTitles { it - title }

    private suspend fun updateSectionTitles(change: (List<String>) -> List<String>) = update { contents ->
        contents.copy(settings = contents.settings.copy(sectionTitles = change(contents.settings.sectionTitles)))
    }

    suspend fun toggleFavorite(id: String) = update { contents ->
        contents.copy(
            ideas = contents.ideas.map {
                // A completed idea keeps what it had; it cannot be marked any more.
                if (it.id == id && it.completion == null) it.copy(favorite = !it.favorite) else it
            },
        )
    }

    suspend fun delete(id: String) = update { contents ->
        contents.copy(ideas = contents.ideas.filterNot { it.id == id })
    }

    suspend fun createCategory(input: String): IdeaCategory {
        val id = Uuid.random().toString()
        val contents = update {
            val name = categoryName(input, it.categories)
            it.copy(categories = it.categories + IdeaCategory(id, name))
        }
        return contents.categories.last()
    }

    suspend fun renameCategory(id: String, input: String): NotebookContents = update { contents ->
        check(contents.categories.any { it.id == id })
        val name = categoryName(input, contents.categories.filterNot { it.id == id })
        contents.copy(categories = contents.categories.map { if (it.id == id) it.copy(name = name) else it })
    }

    suspend fun deleteCategory(id: String): NotebookContents = update { contents ->
        contents.copy(
            categories = contents.categories.filterNot { it.id == id },
            ideas = contents.ideas.map { idea ->
                if (id in idea.categoryIds) idea.copy(categoryIds = idea.categoryIds - id) else idea
            },
        )
    }

    suspend fun createProject(input: String, style: ProjectStyle = ProjectStyle()): IdeaProject {
        val id = Uuid.random().toString()
        val contents = update {
            val name = projectName(input, it.projects)
            it.copy(projects = it.projects + IdeaProject(id, name, style.icon, style.color))
        }
        return contents.projects.last()
    }

    suspend fun editProject(id: String, input: String, style: ProjectStyle): NotebookContents = update { contents ->
        check(contents.projects.any { it.id == id })
        val name = projectName(input, contents.projects.filterNot { it.id == id })
        contents.copy(
            projects = contents.projects.map {
                if (it.id == id) it.copy(name = name, icon = style.icon, color = style.color) else it
            },
        )
    }

    /** Removes the project; its ideas stay in the notebook without a project. */
    suspend fun deleteProject(id: String): NotebookContents = update { contents ->
        contents.copy(
            projects = contents.projects.filterNot { it.id == id },
            ideas = contents.ideas.map { idea -> if (idea.projectId == id) idea.copy(projectId = null) else idea },
        )
    }

    private suspend fun update(change: (NotebookContents) -> NotebookContents): NotebookContents = lock.withLock {
        val stored = repository.load()
        change(stored).also { changed ->
            loggingRemovals(stored.syncKeys() - changed.syncKeys()) { store(changed) }
        }
    }

    private suspend fun updateIfChanged(
        arriving: Set<SyncKey> = emptySet(),
        change: (NotebookContents) -> NotebookContents,
    ): NotebookContents = lock.withLock {
        val stored = repository.load()
        val changed = change(stored)
        loggingRemovals(stored.syncKeys() + arriving - changed.syncKeys()) {
            // Shown even if nothing changes: an earlier write may have been cancelled once it was already on the disk.
            if (changed == stored) savedContents.value = stored else store(changed)
        }
        changed
    }

    private suspend fun store(contents: NotebookContents) {
        repository.replace(contents)
        savedContents.value = contents
    }

    /** Logs [removed] before [write], because a cut between the two must not bring the items back. */
    private suspend fun loggingRemovals(removed: Set<SyncKey>, write: suspend () -> Unit) {
        if (removals == null) return write()
        if (removed.isNotEmpty()) saveRemovals(loadRemovals() + removed)
        try {
            write()
        } finally {
            withContext(NonCancellable) { forgetUndoneRemovals() }
        }
    }

    /**
     * An item that is in the notebook, because it came back or could not be removed, must not stay in the log: if an
     * older notebook without it were restored, it would look deleted by the user.
     */
    private suspend fun forgetUndoneRemovals() {
        val removed = loadRemovals()
        if (removed.isEmpty()) return
        val stored = try {
            repository.load().syncKeys()
        } catch (_: Exception) {
            return // Any error of the write itself is the one to report.
        }
        if (removed.any(stored::contains)) saveRemovals(removed - stored)
    }

    // A log that fails never prevents saving: without it, what was removed comes back from the other devices.

    private suspend fun loadRemovals(): Set<SyncKey> = try {
        removals?.load().orEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        emptySet()
    }

    private suspend fun saveRemovals(removed: Set<SyncKey>) {
        try {
            removals?.save(removed)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
        }
    }
}
