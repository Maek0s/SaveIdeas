package com.maek0s.saveideas.application

import com.maek0s.saveideas.application.sync.asCopy
import com.maek0s.saveideas.application.sync.mergeIdeaText
import com.maek0s.saveideas.application.sync.mergeValue
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.NotebookContents

/** [copy] has the text of the editor when [idea] had to keep a different one. */
internal data class DraftMerge(val idea: Idea, val copy: Idea?)

/**
 * Applies to [stored] what [draft] changed from [opened], with the rules of two devices that edit at once:
 * [stored] plays the part of the other device. If it has not changed since, [draft] is taken as it is.
 */
internal fun mergeDraft(opened: Idea, draft: IdeaDraft, stored: Idea, now: Long, newId: () -> String): DraftMerge {
    val edited = stored.copy(
        title = draft.title, details = draft.details, categoryIds = draft.categoryIds, projectId = draft.projectId,
        unfinished = draft.unfinished,
    ).trimmed()
    val text = mergeIdeaText(opened.trimmed(), edited, stored.trimmed())
    // A reminder that fired while the editor was open was not changed by anyone.
    val fired = stored.remindAt == null && opened.remindAt != null && opened.remindAt <= now
    val remindAt = if (fired) draft.remindAt else mergeValue(opened.remindAt, draft.remindAt, stored.remindAt)
    val merged = stored.copy(
        title = text.title,
        details = text.details,
        categoryIds = if (stored.categoryIds.toSet() == opened.categoryIds.toSet()) edited.categoryIds else stored.categoryIds,
        projectId = mergeValue(opened.projectId, edited.projectId, stored.projectId),
        // A past reminder coming back from an editor that was open while it fired must not fire again; one that is
        // still pending in storage (not delivered yet) is kept. A completed idea has no reminder, even if the
        // editor was opened before it was completed.
        remindAt = remindAt?.takeIf { stored.completion == null && (it > now || it == stored.remindAt) },
        unfinished = stored.completion == null && mergeValue(opened.unfinished, draft.unfinished, stored.unfinished),
    )
    val copy = if (text.copy) edited.asCopy(newId(), now) else null
    return DraftMerge(if (copy != null && merged == stored) stored else merged.copy(updatedAt = now), copy)
}

/** Without the categories and the project that are not in [contents]. */
internal fun IdeaDraft.withKnownReferences(contents: NotebookContents) =
    copy(categoryIds = contents.knownCategories(categoryIds), projectId = contents.knownProject(projectId))

internal fun Idea.withKnownReferences(contents: NotebookContents) =
    copy(categoryIds = contents.knownCategories(categoryIds), projectId = contents.knownProject(projectId))

private fun NotebookContents.knownCategories(ids: List<String>): List<String> {
    val known = categories.mapTo(mutableSetOf(), IdeaCategory::id)
    return ids.distinct().filter(known::contains)
}

private fun NotebookContents.knownProject(id: String?): String? = id?.takeIf { projects.any { project -> project.id == it } }

private fun Idea.trimmed() = copy(title = title.trim(), details = details.trim())
