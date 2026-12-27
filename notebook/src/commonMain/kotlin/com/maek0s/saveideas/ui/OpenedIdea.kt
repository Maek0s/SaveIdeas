package com.maek0s.saveideas.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import com.maek0s.saveideas.domain.Idea
import kotlinx.serialization.json.Json

/** As text, because Android can only keep simple values when it closes the process. */
internal val IdeaSaver = Saver<Idea?, String>(
    save = { idea -> idea?.let { Json.encodeToString(it) } },
    restore = { Json.decodeFromString<Idea>(it) },
)

/**
 * The idea in the editor as it was opened or as the editor last stored it; null while there is none. It is kept
 * with the text being written, also if the process is closed: without it a change made elsewhere would be
 * overwritten, and an idea deleted elsewhere could not come back.
 */
@Composable
internal fun rememberOpenedIdea(ideas: List<Idea>): MutableState<Idea?> {
    val opened = rememberSaveable(stateSaver = IdeaSaver) { mutableStateOf(null) }
    val stored = ideas.find { it.id == opened.value?.id }
    LaunchedEffect(stored) { opened.value = opened.value?.following(stored) }
    return opened
}

/**
 * Takes from [stored] what the editor does not write, such as a send, so that it is not lost if the idea is
 * deleted elsewhere. What the editor writes stays as it was opened, to know what has changed since.
 */
internal fun Idea.following(stored: Idea?): Idea = if (stored?.id != id) this else stored.copy(
    title = title, details = details, categoryIds = categoryIds, projectId = projectId, remindAt = remindAt,
    unfinished = unfinished,
)
