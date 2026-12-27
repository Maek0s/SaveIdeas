package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

/** The actions that the editor asks to confirm. */
internal enum class Confirmation { Discard, Delete, Resend }

/** Replaces the fields of the editor while [confirm] waits for an answer. */
@Composable
internal fun EditorConfirmation(
    confirm: Confirmation,
    busy: Boolean,
    error: String?,
    onBack: () -> Unit,
    onDiscard: () -> Unit,
    onDelete: () -> Unit,
    onResend: () -> Unit,
) {
    val deleting = confirm == Confirmation.Delete
    val resending = confirm == Confirmation.Resend
    NotebookText(
        when {
            deleting -> "La idea se eliminará de este dispositivo."
            resending -> "Claude iniciará otro desarrollo y volverá a consumir tu suscripción."
            else -> "Perderás los cambios que todavía no has guardado."
        },
        color = notebookColors.secondary,
    )
    EditorError(error)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotebookButton("Volver a la idea", onBack, enabled = !busy, style = ActionStyle.Secondary)
        if (resending) {
            NotebookButton("Enviar de nuevo", onResend, enabled = !busy)
        } else {
            NotebookButton(
                if (!deleting) "Descartar cambios" else if (busy) "Eliminando…" else "Eliminar idea",
                { if (deleting) onDelete() else onDiscard() },
                enabled = !busy,
                style = ActionStyle.Destructive,
            )
        }
    }
}
