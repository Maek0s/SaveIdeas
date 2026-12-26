package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.categoryName
import com.maek0s.saveideas.domain.projectName
import kotlin.time.Clock
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface IdeaRepository {
    suspend fun load(): NotebookContents
    suspend fun replace(contents: NotebookContents)
}

@OptIn(ExperimentalUuidApi::class)
class IdeaNotebook(
    private val repository: IdeaRepository,
    private val timestamp: () -> Long = { Clock.System.now().toEpochMilliseconds() },
) {
    private val lock = Mutex()
    private val savedContents = MutableStateFlow<NotebookContents?>(null)
    val contents = savedContents.asStateFlow()

    suspend fun load(): NotebookContents = lock.withLock {
        repository.load().also { savedContents.value = it }
    }

    suspend fun save(draft: IdeaDraft, id: String?): List<Idea> {
        val title = draft.title.trim()
        require(title.isNotEmpty()) { "El título es obligatorio." }
        val details = draft.details.trim()
        return update { contents ->
            val now = timestamp()
            val categoryIds = draft.categoryIds.distinct()
            val knownIds = contents.categories.mapTo(mutableSetOf(), IdeaCategory::id)
            check(knownIds.containsAll(categoryIds))
            val projectId = draft.projectId
            check(projectId == null || contents.projects.any { it.id == projectId })
            // A past reminder coming back from an editor that was open while it fired must not fire again;
            // one that is still pending in storage (not delivered yet) is kept.
            val stored = contents.ideas.find { it.id == id }
            // A completed idea has no reminder, even if the editor was opened before it was completed.
            val remindAt = draft.remindAt?.takeIf { stored?.completion == null && (it > now || it == stored?.remindAt) }
            val unfinished = draft.unfinished && stored?.completion == null
            val ideas = if (id == null) {
                contents.ideas + Idea(
                    id = Uuid.random().toString(),
                    title = title,
                    details = details,
                    favorite = false,
                    createdAt = now,
                    updatedAt = now,
                    categoryIds = categoryIds,
                    projectId = projectId,
                    remindAt = remindAt,
                    unfinished = unfinished,
                )
            } else {
                check(contents.ideas.any { it.id == id })
                contents.ideas.map { idea ->
                    if (idea.id == id) idea.copy(
                        title = title, details = details, updatedAt = now, categoryIds = categoryIds, projectId = projectId,
                        remindAt = remindAt, unfinished = unfinished,
                    ) else idea
                }
            }
            contents.copy(ideas = ideas)
        }.ideas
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
                if (it.id == id && it.completion == null) it.copy(completion = completion, remindAt = null, unfinished = false) else it
            },
        )
    }

    /**
     * Completes the sent ideas whose changes were accepted, as [complete] does, and keeps where the proposal is.
     * Nothing is written when no idea changes.
     */
    suspend fun completeAccepted(proposals: List<Proposal>): NotebookContents = lock.withLock {
        val stored = repository.load()
        val proposalsByIdea = proposals.groupBy(Proposal::ideaId)
        val now = timestamp()
        val ideas = stored.ideas.map { idea ->
            val accepted = idea.completingProposal(proposalsByIdea[idea.id].orEmpty()) ?: return@map idea
            // GitHub sets mergedAt: with this clock behind, reopening could look earlier than the acceptance it undoes.
            val completedAt = maxOf(now, accepted.mergedAt ?: now)
            idea.copy(completion = IdeaCompletion(completedAt, accepted.url), remindAt = null, unfinished = false)
        }
        if (ideas == stored.ideas) stored else stored.copy(ideas = ideas).also { store(it) }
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
                if (it.id == id) it.copy(submission = submission, unconfirmedSendAt = null) else it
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

    suspend fun setDefaultReminder(preset: ReminderPreset): NotebookContents = update { contents ->
        contents.copy(settings = contents.settings.copy(defaultReminder = preset))
    }

    suspend fun toggleFavorite(id: String) = update { contents ->
        contents.copy(ideas = contents.ideas.map { if (it.id == id) it.copy(favorite = !it.favorite) else it })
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

    suspend fun createProject(input: String): IdeaProject {
        val id = Uuid.random().toString()
        val contents = update {
            val name = projectName(input, it.projects)
            it.copy(projects = it.projects + IdeaProject(id, name))
        }
        return contents.projects.last()
    }

    suspend fun renameProject(id: String, input: String): NotebookContents = update { contents ->
        check(contents.projects.any { it.id == id })
        val name = projectName(input, contents.projects.filterNot { it.id == id })
        contents.copy(projects = contents.projects.map { if (it.id == id) it.copy(name = name) else it })
    }

    /** Removes the project; its ideas stay in the notebook without a project. */
    suspend fun deleteProject(id: String): NotebookContents = update { contents ->
        contents.copy(
            projects = contents.projects.filterNot { it.id == id },
            ideas = contents.ideas.map { idea -> if (idea.projectId == id) idea.copy(projectId = null) else idea },
        )
    }

    private suspend fun update(change: (NotebookContents) -> NotebookContents): NotebookContents = lock.withLock {
        change(repository.load()).also { store(it) }
    }

    private suspend fun store(contents: NotebookContents) {
        repository.replace(contents)
        savedContents.value = contents
    }
}
