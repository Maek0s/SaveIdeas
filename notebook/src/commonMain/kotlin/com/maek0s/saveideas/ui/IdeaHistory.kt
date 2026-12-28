package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.Idea
import kotlin.time.Instant
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime

internal data class HistoryEntry(val at: Long, val label: String, val detail: String? = null)

/** What is known to have happened to [idea], oldest first. Only the latest send and answer are kept. */
internal fun ideaHistory(idea: Idea): List<HistoryEntry> = listOfNotNull(
    HistoryEntry(idea.createdAt, "Guardada"),
    HistoryEntry(idea.updatedAt, "Última edición").takeIf { idea.updatedAt != idea.createdAt },
    idea.submission?.let { HistoryEntry(it.sentAt, "Enviada a desarrollo") },
    idea.unconfirmedSendAt?.let { HistoryEntry(it, "Envío sin confirmar") },
    idea.answer?.let { HistoryEntry(it.receivedAt, "Claude respondió", it.text) },
    idea.reopenedAt?.let { HistoryEntry(it, "Marcada como pendiente") },
    idea.completion?.let {
        HistoryEntry(it.completedAt, if (it.proposalUrl == null) "Completada" else "Completada con los cambios aceptados")
    },
).sortedBy(HistoryEntry::at)

private fun dateAndTime(millis: Long): String {
    val time = Instant.fromEpochMilliseconds(millis).toLocalDateTime(TimeZone.currentSystemDefault())
    return "${shortDate(millis)}, ${time.hour}:${time.minute.toString().padStart(2, '0')}"
}

/** The history of an idea, closed until it is asked for. */
@Composable
internal fun IdeaHistory(idea: Idea) {
    var open by rememberSaveable { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotebookButton(if (open) "Ocultar registro" else "Ver registro", { open = !open }, style = ActionStyle.Quiet)
        if (open) {
            for (entry in ideaHistory(idea)) {
                Column(Modifier.fillMaxWidth()) {
                    NotebookText("${dateAndTime(entry.at)} · ${entry.label}", role = TextRole.Small, color = notebookColors.secondary)
                    entry.detail?.let { NotebookText(it, role = TextRole.Small) }
                }
            }
        }
    }
}
