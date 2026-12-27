package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.ProposalCheck

/** What the GitHub part says about the stored token. */
internal enum class TokenNotice(val message: String) {
    Rejected("GitHub no reconoce la clave."),
    Saved("Token guardado."),
}

internal fun tokenNotice(rejected: Boolean, justSaved: Boolean): TokenNotice? = when {
    rejected -> TokenNotice.Rejected
    justSaved -> TokenNotice.Saved
    else -> null
}

/** A damaged token does not count as [saved], but it is [rejected] until it is deleted or replaced. */
internal fun canDeleteToken(saved: Boolean, rejected: Boolean): Boolean = saved || rejected

/**
 * The GitHub part of the connection screen; the saved token is never shown.
 *
 * The screen keeps the typed [token] and whether [deleting] asks for confirmation, because Back depends on them and
 * the other part can cover this one.
 */
@Composable
internal fun GitHubConnection(
    proposals: ProposalCheck,
    changes: ConnectionChanges,
    token: String,
    onTokenChange: (String) -> Unit,
    deleting: Boolean,
    onDeletingChange: (Boolean) -> Unit,
) {
    val colors = notebookColors
    val saved by proposals.keySaved.collectAsState()
    val rejected by proposals.keyRejected.collectAsState()
    // Both belong to what was on view, so they start again when the confirmation opens or closes.
    var issue by remember(deleting) { mutableStateOf<String?>(null) }
    var justSaved by remember(deleting) { mutableStateOf(false) }
    val enabled = !changes.working
    val announced = Modifier.semantics { liveRegion = LiveRegionMode.Polite }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        NotebookText("GitHub (opcional)", Modifier.semantics { heading() }, role = TextRole.Card)
        NotebookText(
            "Con un token de solo lectura, SaveIdeas sigue las ideas enviadas: te avisa de lo que necesite tu atención o " +
                "tengas que probar y completa las demás. " +
                "Créalo con acceso a todos tus repositorios y solo el permiso Pull requests, de lectura.",
            color = colors.secondary,
        )
        if (deleting) {
            NotebookText("Las ideas enviadas dejarán de actualizarse hasta que pegues otro token.", announced)
        } else {
            NotebookField(
                value = token,
                onValueChange = { onTokenChange(it); issue = null; justSaved = false },
                label = "Token",
                placeholder = "",
                modifier = Modifier.fillMaxWidth(),
                hint = if (saved) "Hay un token guardado. Escribe otro solo si quieres cambiarlo." else null,
                readOnly = !enabled,
                kind = FieldKind.Secret,
            )
        }
        tokenNotice(rejected, justSaved)?.let {
            NotebookText(it.message, announced, color = if (it == TokenNotice.Rejected) colors.danger else colors.text)
        }
        issue?.let { NotebookText(it, announced, color = colors.danger) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (deleting) {
                NotebookButton("Cancelar", { onDeletingChange(false) }, enabled = enabled, style = ActionStyle.Secondary)
                NotebookButton("Borrar token", {
                    issue = null
                    changes.run("No se pudo borrar el token. Vuelve a intentarlo.", { proposals.clearKey() }) { failure ->
                        issue = failure
                        if (failure == null) {
                            onTokenChange("")
                            onDeletingChange(false)
                        }
                    }
                }, enabled = enabled, style = ActionStyle.Destructive, icon = Glyph.Trash)
            } else {
                NotebookButton("Guardar token", {
                    issue = null
                    justSaved = false
                    changes.run("No se pudo guardar el token. Vuelve a intentarlo.", { proposals.saveKey(token) }) { failure ->
                        issue = failure
                        if (failure == null) {
                            onTokenChange("")
                            justSaved = true
                        }
                    }
                }, enabled = enabled)
                if (canDeleteToken(saved, rejected)) {
                    NotebookButton(
                        "Borrar token", { onDeletingChange(true) },
                        enabled = enabled, style = ActionStyle.Destructive, icon = Glyph.Trash,
                    )
                }
            }
        }
    }
}
