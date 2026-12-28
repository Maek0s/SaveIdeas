package com.maek0s.saveideas.application.sync

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.IdeaProgress
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.ProjectStyle
import com.maek0s.saveideas.domain.completed
import com.maek0s.saveideas.domain.completedIfTested
import com.maek0s.saveideas.domain.searchKey
import kotlinx.serialization.json.JsonObject

private const val TITLE_LIMIT = 140
private const val COPY_SUFFIX = " (copia)"

/**
 * Applies [remote], the items that changed in the server or were just sent, to [local]. [base] is the last
 * state of the server this device knew. Repeating it, also with [remote] already in [base], changes nothing.
 */
internal fun merge(
    local: NotebookContents,
    base: Map<SyncKey, SyncItem>,
    remote: List<SyncItem>,
    now: Long,
    newId: () -> String,
): NotebookContents {
    val localData = local.syncData()
    val received = remote.associateBy(SyncItem::key)
    val projects = mergeNames(SyncKind.Project, localData, base, received)
    val categories = mergeNames(SyncKind.Category, localData, base, received)

    // The three versions of an idea are compared with these references, so joining or deleting a project or a
    // category does not count as an edit of its ideas.
    fun Idea.withCurrentReferences() = copy(
        projectId = projectId?.let(projects::currentId),
        categoryIds = categoryIds.mapNotNull(categories::currentId).distinct(),
    )

    val copies = mutableListOf<Idea>()

    fun mergeIdea(key: SyncKey, stored: Idea?): Idea? {
        val item = received[key] ?: return stored?.withCurrentReferences()
        // As the server would return it, so that text it cannot store is not taken for an edit.
        val here = localData[key]?.let { decodeIdea(key, it).withCurrentReferences() }
        val before = base[key]?.data?.let { decodeIdea(key, it).withCurrentReferences() }
        val there = item.data?.let { decodeIdea(key, it).withCurrentReferences() }
        val merged = when {
            here == null -> there?.takeIf { before == null || it.isEditOf(before) }
            there == null -> here.takeIf { before == null || it.isEditOf(before) }
            else -> {
                val text = mergeIdeaText(before, here, there)
                if (text.copy) copies += here.asCopy(newId(), now)
                mergeIdeaData(before, here, there, now).copy(title = text.title, details = text.details)
            }
        }
        return if (merged == here) stored?.withCurrentReferences() else merged
    }

    val storedIds = local.ideas.mapTo(mutableSetOf(), Idea::id)
    val ideas = local.ideas.mapNotNull { mergeIdea(SyncKey(SyncKind.Idea, it.id), it) } +
        received.keys.filter { it.kind == SyncKind.Idea && it.id !in storedIds }.mapNotNull { mergeIdea(it, null) }
    return local.copy(
        ideas = (ideas + copies).map { idea ->
            // What was left to try may have been done between the two devices.
            idea.completion?.let(idea::completed) ?: idea.completedIfTested(now)
        },
        categories = categories.current.map { (id, item) -> IdeaCategory(id, item.name) },
        projects = projects.current.map { (id, item) -> IdeaProject(id, item.name, item.style.icon, item.style.color) },
    )
}

/** [copy] is true when both sides changed the same text differently; the local text then needs its own idea. */
internal data class IdeaTextMerge(val title: String, val details: String, val copy: Boolean)

/** Without [base] there is no common version, so any difference is a conflict. */
internal fun mergeIdeaText(base: Idea?, local: Idea, remote: Idea): IdeaTextMerge {
    fun conflict(text: (Idea) -> String) = text(local) != text(remote) &&
        (base == null || text(local) != text(base) && text(remote) != text(base))
    // The remote text is kept whole: mixing a title and details written apart could make no sense.
    if (base == null || conflict(Idea::title) || conflict(Idea::details)) {
        return IdeaTextMerge(remote.title, remote.details, copy = conflict(Idea::title) || conflict(Idea::details))
    }
    return IdeaTextMerge(
        title = mergeValue(base.title, local.title, remote.title),
        details = mergeValue(base.details, local.details, remote.details),
        copy = false,
    )
}

/** A title with no room for the suffix stays as it is: the text of the user is never cut. */
internal fun copyTitle(title: String): String =
    if (title.length + COPY_SUFFIX.length <= TITLE_LIMIT) title + COPY_SUFFIX else title

internal fun Idea.asCopy(id: String, now: Long) = Idea(
    id = id,
    title = copyTitle(title),
    details = details,
    favorite = false,
    createdAt = now,
    updatedAt = now,
    categoryIds = categoryIds,
    projectId = projectId,
    unfinished = unfinished,
    legacyTags = legacyTags,
)

/**
 * A reminder that fired is not an edit; changing it in the editor also changes [Idea.updatedAt]. Nor is what was
 * learnt of its development, which would bring back an idea deleted elsewhere.
 */
private fun Idea.isEditOf(base: Idea) = copy(remindAt = null, progress = null, answer = null) !=
    base.copy(remindAt = null, progress = null, answer = null)

/** When both sides changed a value, the one that reached the server first stays. */
internal fun <T> mergeValue(base: T, local: T, remote: T): T = if (remote == base) local else remote

/** A reminder that fired there is not a change of the user, so it does not replace one that was moved here. */
private fun mergeReminder(base: Long?, local: Long?, remote: Long?, now: Long): Long? {
    val firedThere = remote == null && base != null && base <= now
    return if (firedThere && local != base) local else mergeValue(base, local, remote)
}

/** What was tried on each side counts, if both have the same things to try. */
private fun mergeProgress(base: IdeaProgress?, local: IdeaProgress?, remote: IdeaProgress?): IdeaProgress? {
    if (local == null || remote == null || local.copy(checks = remote.checks) != remote) return mergeValue(base, local, remote)
    fun done(progress: IdeaProgress?, text: String) = progress?.checks?.find { it.text == text }?.done == true
    val latest = mergeValue(base, local, remote) ?: remote
    return latest.copy(checks = latest.checks.map { (text) ->
        ManualCheck(text, mergeValue(done(base, text), done(local, text), done(remote, text)))
    })
}

/** Everything but the text. */
private fun mergeIdeaData(base: Idea?, local: Idea, remote: Idea, now: Long): Idea {
    // Without a common version, whatever either side has set counts as a change.
    val before = base ?: Idea(remote.id, "", "", favorite = false, createdAt = 0, updatedAt = 0)
    fun <T> merged(value: (Idea) -> T): T = mergeValue(value(before), value(local), value(remote))

    fun send(idea: Idea) = idea.submission to idea.unconfirmedSendAt
    val (submission, unconfirmedSendAt) =
        if (send(local) != send(before) && send(remote) != send(before)) {
            // Both sent it: the latest send stays, and a known one before a doubtful one.
            send(listOf(remote, local).maxWith(compareBy({ it.submission?.sentAt }, { it.unconfirmedSendAt })))
        } else merged(::send)
    // It belongs to one send, so it goes with the one that stays.
    val progress = when {
        local.submission == remote.submission -> mergeProgress(before.progress, local.progress, remote.progress)
        submission == local.submission -> local.progress
        else -> remote.progress
    }
    // The one read last: each device notes when it first saw it.
    val answer = if (local.answer?.text == remote.answer?.text) remote.answer
    else listOfNotNull(remote.answer, local.answer).maxByOrNull { it.receivedAt }
    val (completion, reopenedAt) = merged { it.completion to it.reopenedAt }
    return remote.copy(
        favorite = merged(Idea::favorite),
        createdAt = merged(Idea::createdAt),
        updatedAt = maxOf(local.updatedAt, remote.updatedAt),
        categoryIds = merged(Idea::categoryIds),
        projectId = merged(Idea::projectId),
        remindAt = mergeReminder(before.remindAt, local.remindAt, remote.remindAt, now),
        submission = submission,
        unconfirmedSendAt = unconfirmedSendAt,
        completion = completion,
        reopenedAt = reopenedAt,
        unfinished = merged(Idea::unfinished),
        progress = progress,
        answer = answer,
        legacyTags = merged(Idea::legacyTags),
    )
}

/** The merged projects or categories, by id, and where the ideas that used a missing one must point. */
private class MergedNames(val current: Map<String, NamedItem>, private val knownNames: (String) -> List<String>) {
    private val idsByName = current.entries.associate { (id, item) -> item.name.searchKey() to id }

    /**
     * The id itself, the one that took its place because they had the same name, or null if it was deleted. The
     * other device may have joined them, so what is known of a missing one counts too.
     */
    fun currentId(id: String): String? =
        if (id in current) id else knownNames(id).firstNotNullOfOrNull { idsByName[it.searchKey()] }
}

/** Without a common version, whatever the other side has stays. */
private fun mergeNamed(base: NamedItem?, local: NamedItem, remote: NamedItem): NamedItem = if (base == null) remote else NamedItem(
    mergeValue(base.name, local.name, remote.name),
    ProjectStyle(
        mergeValue(base.style.icon, local.style.icon, remote.style.icon),
        mergeValue(base.style.color, local.style.color, remote.style.color),
    ),
)

private fun mergeNames(
    kind: SyncKind,
    localData: Map<SyncKey, JsonObject>,
    base: Map<SyncKey, SyncItem>,
    received: Map<SyncKey, SyncItem>,
): MergedNames {
    fun items(data: Map<SyncKey, JsonObject?>): Map<String, NamedItem> = buildMap {
        data.forEach { (key, value) -> if (key.kind == kind && value != null) put(key.id, decodeNamed(key, value)) }
    }
    val here = items(localData)
    val before = items(base.mapValues { it.value.data })
    val there = items(received.mapValues { it.value.data })

    val merged = buildMap {
        (here.keys + there.keys).forEach { id ->
            val local = here[id]
            val remote = there[id]
            val item = when {
                SyncKey(kind, id) !in received -> local
                // Missing on one side: deleted there if it was known, which wins over a rename; otherwise new.
                local == null || remote == null -> (local ?: remote).takeIf { id !in before }
                else -> mergeNamed(before[id], local, remote)
            }
            if (item != null) put(id, item)
        }
    }
    // The smallest id stays, so both devices choose the same one without talking to each other.
    val kept = merged.entries.groupBy { it.value.name.searchKey() }.values.mapTo(mutableSetOf()) { same -> same.minOf { it.key } }
    // The name both devices knew goes before a local rename, which the other one could not take into account.
    return MergedNames(merged.filterKeys { it in kept }) { id -> listOfNotNull(merged[id], there[id], before[id], here[id]).map { it.name } }
}
