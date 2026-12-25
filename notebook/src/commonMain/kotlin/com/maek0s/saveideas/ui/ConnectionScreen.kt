package com.maek0s.saveideas.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusTarget
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.ConnectorSettings
import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.ProposalCheck
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Runs a change of the connection; returns null when done, else the message for the user. */
internal suspend fun connectionIssue(fallback: String, change: suspend () -> Unit): String? = try {
    change()
    null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (invalid: InvalidConnection) {
    invalid.message
} catch (_: Exception) {
    // Its text could reveal details of the key, so it is neither shown nor logged.
    fallback
}

/**
 * Runs one change of the saved keys at a time, so no part of the screen is used while another is saving.
 * [onStart] is called whenever one starts.
 */
@Stable
internal class ConnectionChanges(private val scope: CoroutineScope, private val onStart: () -> Unit) {
    var working by mutableStateOf(false)
        private set

    /** Ignored while another one is running. [onResult] receives null when done, else the message for the user. */
    fun run(fallback: String, change: suspend () -> Unit, onResult: (issue: String?) -> Unit) {
        if (working) return
        working = true
        onStart()
        scope.launch {
            try {
                onResult(connectionIssue(fallback, change))
            } finally {
                working = false
            }
        }
    }
}

/**
 * A place, set with [modifier], that takes the focus from a text field so its keyboard closes. Tab goes on from there
 * and never stops at it. The focus is moved and not cleared, because Android 8 and earlier would give it back to the
 * first field.
 */
@Stable
private class FocusRest {
    private val requester = FocusRequester()
    private var focusable by mutableStateOf(false)
    private var focused = false

    val modifier = Modifier
        .focusRequester(requester)
        .onFocusChanged {
            // Taking the focus from a field also reports a moment without it, which must not count as leaving.
            if (focused && !it.isFocused) focusable = false
            focused = it.isFocused
        }
        .focusProperties { canFocus = focusable }
        .focusTarget()

    fun takeFocus() {
        focusable = true
        requester.requestFocus()
    }
}

/** Shown after saving the connection when the typed [token] is still to be saved; null when nothing would be lost. */
internal fun unsavedTokenNotice(token: String): String? =
    if (token.isBlank()) null else "Conexión guardada. Falta guardar el token."

/** What Back does in the connection screen. */
internal enum class BackStep { Wait, KeepConnection, KeepToken, Close }

internal fun backStep(working: Boolean, deletingConnection: Boolean, deletingToken: Boolean): BackStep = when {
    working -> BackStep.Wait
    // This confirmation covers the whole screen, the one of the token included.
    deletingConnection -> BackStep.KeepConnection
    deletingToken -> BackStep.KeepToken
    else -> BackStep.Close
}

/**
 * The synchronization of [sync], if this build has it, and where ideas can be sent from here, the address and key
 * that [settings] keeps and the token of [proposals], if accepted changes are looked up. The saved keys are never shown.
 */
@Composable
internal fun ConnectionScreen(
    settings: ConnectorSettings?,
    proposals: ProposalCheck?,
    sync: SyncAccess?,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
) {
    val close = {
        sync?.leaveScreen()
        onClose()
    }
    if (settings == null) {
        handleBack(true, close)
        NotebookScreen("Conexión", close) {
            ConnectionParts(rememberScrollState()) { if (sync != null) SyncSection(sync) }
        }
        return
    }
    val colors = notebookColors
    val scope = rememberCoroutineScope()
    val savedAddress by settings.address.collectAsState()
    var address by rememberSaveable { mutableStateOf(settings.address.value.orEmpty()) }
    // Not saveable, so Android never stores the typed keys with the screen state.
    var key by remember { mutableStateOf("") }
    var token by remember { mutableStateOf("") }
    var issue by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    val rest = remember { FocusRest() }
    val changes = remember(scope) {
        ConnectionChanges(scope) {
            notice = null
            // A field that kept the focus would open the keyboard again after the change, on top of its result.
            rest.takeFocus()
        }
    }
    val working = changes.working
    var deleting by rememberSaveable { mutableStateOf(false) }
    var deletingToken by rememberSaveable { mutableStateOf(false) }

    val goBack = {
        when (backStep(changes.working, deleting, deletingToken)) {
            BackStep.Wait -> Unit
            BackStep.KeepConnection -> { issue = null; deleting = false }
            BackStep.KeepToken -> deletingToken = false
            BackStep.Close -> close()
        }
    }

    fun change(fallback: String, action: suspend () -> Unit, onDone: () -> Unit) {
        issue = null
        changes.run(fallback, action) { failure -> if (failure == null) onDone() else issue = failure }
    }

    val scroll = key(deleting) { rememberScrollState() }
    handleBack(true, goBack)
    NotebookScreen(if (deleting) "¿Borrar la conexión?" else "Conexión", goBack, backEnabled = !working) {
        ConnectionParts(scroll, rest.modifier) {
            if (deleting) {
                NotebookText("Para volver a enviar ideas tendrás que pegar la clave otra vez.", color = colors.secondary)
            } else {
                if (sync != null) {
                    SyncSection(sync)
                    PartDivider()
                    NotebookText("Claude", Modifier.semantics { heading() }, role = TextRole.Card)
                }
                NotebookText(
                    "Pega aquí la dirección y la clave de tu tarea de Claude. " +
                        "Las encuentras en claude.ai/code/routines, en la activación por API de la tarea.",
                    color = colors.secondary,
                )
                NotebookField(
                    value = address,
                    onValueChange = { address = it; issue = null; notice = null },
                    label = "Dirección",
                    placeholder = "",
                    modifier = Modifier.fillMaxWidth(),
                    readOnly = working,
                    kind = FieldKind.Address,
                )
                NotebookField(
                    value = key,
                    onValueChange = { key = it; issue = null; notice = null },
                    label = "Clave",
                    placeholder = "",
                    modifier = Modifier.fillMaxWidth(),
                    hint = if (savedAddress == null) null
                    else "Hay una clave guardada. Escribe otra solo si quieres cambiarla.",
                    readOnly = working,
                    kind = FieldKind.Secret,
                )
            }
            issue?.let {
                NotebookText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }, color = colors.danger)
            }
            notice?.let { NotebookText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (deleting) {
                    NotebookButton("Cancelar", goBack, enabled = !working, style = ActionStyle.Secondary)
                    NotebookButton("Borrar conexión", {
                        change("No se pudo borrar la conexión. Vuelve a intentarlo.", { settings.clear() }) {
                            address = ""
                            key = ""
                            deleting = false
                        }
                    }, enabled = !working, style = ActionStyle.Destructive, icon = Glyph.Trash)
                } else {
                    NotebookButton("Guardar conexión", {
                        change("No se pudo guardar la conexión. Vuelve a intentarlo.", { settings.save(address, key) }) {
                            notice = unsavedTokenNotice(token)
                            if (notice == null) close() else key = ""
                        }
                    }, enabled = !working)
                    if (savedAddress != null) {
                        NotebookButton(
                            "Borrar conexión", { issue = null; notice = null; deleting = true },
                            enabled = !working, style = ActionStyle.Destructive, icon = Glyph.Trash,
                        )
                    }
                }
            }
            if (proposals != null && !deleting) {
                PartDivider()
                GitHubConnection(
                    proposals, changes,
                    token = token, onTokenChange = { token = it; notice = null },
                    deleting = deletingToken, onDeletingChange = { deletingToken = it },
                )
            }
        }
    }
}

@Composable
private fun ConnectionParts(scroll: ScrollState, modifier: Modifier = Modifier, parts: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().imePadding().then(modifier), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 700.dp).fillMaxWidth().verticalScroll(scroll)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = parts)
        }
    }
}

@Composable
private fun PartDivider() = Box(Modifier.padding(vertical = 16.dp)) { NotebookDivider() }
