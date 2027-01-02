package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.inDevelopment
import kotlin.time.Clock
import kotlin.time.Instant
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

internal fun currentMillis(): Long = Clock.System.now().toEpochMilliseconds()

/** "hoy a las 10:30", "mañana a las 09:00" or "el 24/12/2026 a las 18:15", in the device's time zone. */
internal fun reminderMoment(millis: Long, now: Long = currentMillis()): String {
    val zone = TimeZone.currentSystemDefault()
    val at = Instant.fromEpochMilliseconds(millis).toLocalDateTime(zone)
    val today = Instant.fromEpochMilliseconds(now).toLocalDateTime(zone).date
    val time = "${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
    val day = when (at.date) {
        today -> "hoy"
        today.plus(1, DateTimeUnit.DAY) -> "mañana"
        else -> "el ${at.day}/${at.month.ordinal + 1}/${at.year}"
    }
    return "$day a las $time"
}

/** When a reminder that is set will show. */
internal fun reminderLabel(remindAt: Long, now: Long = currentMillis()): String =
    if (remindAt <= now) "Pendiente de aviso" else reminderMoment(remindAt, now).replaceFirstChar(Char::uppercase)

/**
 * What the user misses while the system does not show the notifications of the app, or null if it is nothing.
 * The sent ideas only have news when [following] them.
 */
fun unseenNotifications(ideas: List<Idea>, following: Boolean): String? {
    val missed = listOfNotNull(
        "los recordatorios".takeIf { ideas.any { it.remindAt != null } },
        "las novedades de las ideas enviadas".takeIf { following && ideas.any(Idea::inDevelopment) },
    )
    if (missed.isEmpty()) return null
    return "Las notificaciones están desactivadas y no te llegarán ${missed.joinToString(" ni ")}."
}

/** What to tell the user while the system may delay the reminders of the app, or null without any. */
fun lateReminders(ideas: List<Idea>): String? =
    "Android puede retrasar los recordatorios.".takeIf { ideas.any { it.remindAt != null } }

/** Changes a reminder that is already set. [chosen] is null when it was set before opening the editor. */
@Composable
internal fun ReminderPanel(
    remindAt: Long?,
    chosen: ReminderPreset?,
    defaultPreset: ReminderPreset,
    busy: Boolean,
    onChange: (ReminderPreset?) -> Unit,
    onSetDefault: (ReminderPreset) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column {
            NotebookText("Recordar en", Modifier.semantics { heading() }, role = TextRole.Card)
            if (remindAt != null) NotebookText(reminderLabel(remindAt), role = TextRole.Small, color = notebookColors.secondary)
        }
        Chips(Modifier.selectableGroup()) {
            for (preset in ReminderPreset.offered) {
                FilterChip(preset.label, preset == chosen, enabled = !busy) { onChange(preset) }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (chosen != null && chosen != defaultPreset) {
                NotebookButton(
                    "Usar siempre ${chosen.label}", { onSetDefault(chosen) },
                    enabled = !busy, style = ActionStyle.Quiet, icon = Glyph.Clock,
                )
            }
            NotebookButton(
                "Quitar recordatorio", { onChange(null) },
                enabled = !busy, style = ActionStyle.Quiet, icon = Glyph.Close,
            )
        }
    }
}
