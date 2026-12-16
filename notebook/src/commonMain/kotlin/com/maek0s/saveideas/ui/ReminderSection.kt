package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.domain.ReminderPreset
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

/**
 * Lets the user be reminded of an idea "in X time".
 *
 * The default delay is one tap away; "Otro plazo" lists every preset and can make the chosen one the new default.
 */
@Composable
internal fun ReminderSection(
    remindAt: Long?,
    defaultPreset: ReminderPreset,
    busy: Boolean,
    onChange: (Long?) -> Unit,
    onSetDefault: (ReminderPreset) -> Unit,
) {
    val colors = notebookColors
    var choosing by rememberSaveable { mutableStateOf(false) }
    var makeDefault by rememberSaveable { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NotebookText("Recordatorio", role = TextRole.Action)
        if (remindAt == null) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                NotebookButton("Recordar en ${defaultPreset.label}", {
                    choosing = false
                    onChange(defaultPreset.from(currentMillis()))
                }, enabled = !busy, style = ActionStyle.Secondary, icon = Glyph.Bell)
                NotebookButton(
                    if (choosing) "Ocultar plazos" else "Otro plazo",
                    { choosing = !choosing },
                    enabled = !busy, style = ActionStyle.Quiet,
                )
            }
        } else {
            val now = currentMillis()
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Mark(Glyph.Bell, colors.brandText, Modifier.size(18.dp))
                NotebookText(
                    if (remindAt <= now) "Pendiente de aviso" else "Te lo recordaré ${reminderMoment(remindAt, now)}",
                    Modifier.weight(1f),
                )
                NotebookButton("Cambiar", { choosing = !choosing }, enabled = !busy, style = ActionStyle.Quiet)
                IconAction(Glyph.Close, "Quitar recordatorio", {
                    choosing = false
                    onChange(null)
                }, enabled = !busy)
            }
        }
        if (choosing) {
            FlowRow(
                Modifier.selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                for (preset in ReminderPreset.entries) {
                    val label = if (preset == defaultPreset) "${preset.label} · por defecto" else preset.label
                    CategoryOption(label, selected = false, multiple = false, enabled = !busy, fill = false) {
                        onChange(preset.from(currentMillis()))
                        if (makeDefault && preset != defaultPreset) onSetDefault(preset)
                        makeDefault = false
                        choosing = false
                    }
                }
            }
            CategoryOption(
                "Usar el plazo que elija como opción por defecto", makeDefault, multiple = true, enabled = !busy,
            ) { makeDefault = !makeDefault }
        }
    }
}
