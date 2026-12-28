package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.application.mayHaveArrived
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.domain.needsUser

/** Which button sends the idea; [Resend] may start a second development, so it asks first. */
internal enum class SendButton { Send, Sending, Resend }

internal fun sendButton(sent: Boolean, unconfirmed: Boolean, delivery: Delivery?): SendButton = when {
    delivery == Delivery.Sending -> SendButton.Sending
    sent || unconfirmed || delivery.mayHaveArrived() -> SendButton.Resend
    else -> SendButton.Send
}

/** The latest failure or, after reopening the app, the send whose result was never known. */
internal fun visibleFailure(unconfirmed: Boolean, delivery: Delivery?): SendFailure? = when (delivery) {
    is Delivery.Failed -> delivery.failure
    Delivery.Sending -> null
    null -> if (unconfirmed) SendFailure.Unknown else null
}

/** Where the development of a sent idea is, in a few words. */
fun developmentLabel(idea: Idea): String {
    val progress = idea.progress
    return when {
        idea.completion != null -> "Completada"
        progress == null -> "En desarrollo"
        progress.stage == DevelopmentStage.Checking -> "Comprobando"
        progress.stage == DevelopmentStage.Testing ->
            // With a single thing to try, counting says nothing: once it is done the idea is completed.
            if (progress.checks.size < 2) "Por probar"
            else "Por probar (${progress.checks.count(ManualCheck::done)} de ${progress.checks.size} hechas)"
        else -> "Necesita tu atención"
    }
}

/** What happens with the development and what the user can do; null when there is nothing to add. */
fun developmentNotice(idea: Idea): String? {
    val progress = idea.progress ?: return null
    return when (progress.stage) {
        DevelopmentStage.Checking -> "Los cambios están en GitHub y se están comprobando."
        DevelopmentStage.Stalled -> "La propuesta lleva más de 2 horas sin avanzar. Mira la conversación para saber qué falta."
        DevelopmentStage.Silent -> "Han pasado más de 3 horas y no hay cambios en GitHub. " +
            "Mira la conversación: puede que haya terminado o que necesite algo."
        DevelopmentStage.Blocked -> progress.reason ?: "Claude te necesita para seguir. Mira la conversación."
        DevelopmentStage.Testing -> "Los cambios ya están aplicados. Marca lo que vayas probando: con lo último, la idea se completa."
    }
}

/** What waits for the user in all the [ideas], or null when nothing does. */
fun waitingSummary(ideas: List<Idea>): String? {
    val waiting = ideas.filter(Idea::needsUser)
    val testing = waiting.count { it.progress?.stage == DevelopmentStage.Testing }
    val attention = waiting.size - testing
    return listOfNotNull(
        when (testing) { 0 -> null; 1 -> "1 idea por probar"; else -> "$testing ideas por probar" },
        when (attention) { 0 -> null; 1 -> "1 necesita tu atención"; else -> "$attention necesitan tu atención" },
    ).joinToString(" y ").ifEmpty { null }
}

/** The color of [developmentLabel]. */
internal fun developmentInk(idea: Idea, colors: NotebookColors): Ink = when (idea.progress?.stage) {
    null, DevelopmentStage.Checking -> colors.development
    DevelopmentStage.Testing -> colors.unfinished
    else -> Ink(colors.danger, colors.dangerSurface)
}

/** Whether to offer sending the idea; while its changes are checked or tried, its conversation is the place to go on. */
internal fun canSend(idea: Idea, delivery: Delivery?): Boolean =
    idea.completion == null && delivery != Delivery.Sending &&
        idea.progress?.stage != DevelopmentStage.Checking && idea.progress?.stage != DevelopmentStage.Testing

/** Whether storing an idea ends by offering to send it: when it is new or it just stopped being unfinished. */
internal fun offersDevelopment(new: Boolean, unfinished: Boolean, connected: Boolean, wasUnfinished: Boolean = false): Boolean =
    (new || wasUnfinished) && !unfinished && connected

/** Whether [idea] has the button of its development in the list: it can be sent, or it already was. */
internal fun showsDevelopment(idea: Idea, connected: Boolean, delivery: Delivery?): Boolean = when {
    idea.submission != null -> true
    idea.completion != null -> false
    idea.unconfirmedSendAt != null || delivery != null -> true
    else -> connected && !idea.unfinished
}

/**
 * The development of an idea of the list: sends it, says how it goes, keeps what the user tries and leads to its
 * conversation. Without [development] or [openConversation], this device cannot do that part.
 */
@Composable
internal fun DevelopmentScreen(
    idea: Idea,
    development: IdeaDevelopment?,
    onConnection: () -> Unit,
    openConversation: ((String) -> Unit)?,
    onCheck: (String, Boolean) -> Unit,
    onComplete: () -> Unit,
    error: String?,
    onClose: () -> Unit,
    handleBack: NotebookBackHandler,
) {
    val deliveries = development?.deliveries?.collectAsState()?.value.orEmpty()
    val connected = development?.settings?.address?.collectAsState()?.value != null
    val submission = idea.submission
    val unconfirmed = idea.unconfirmedSendAt != null
    val delivery = deliveries[idea.id]
    val button = sendButton(submission != null, unconfirmed, delivery)
    val failure = visibleFailure(unconfirmed, delivery)
    val again = button == SendButton.Resend
    val sendable = development != null && canSend(idea, delivery)
    val title = when {
        button == SendButton.Sending -> "Enviando a desarrollo…"
        submission != null -> developmentLabel(idea)
        else -> "¿Enviar a desarrollo?"
    }
    handleBack(true, onClose)
    NotebookScreen(title = title, back = onClose, maxWidth = 680.dp) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 680.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Mascot(mascotMood(idea, delivery), Modifier.size(112.dp).align(Alignment.CenterHorizontally))
                NotebookText(idea.title, Modifier.semantics { heading() }, role = TextRole.Section)
                if (failure != null) {
                    NotebookText(
                        failure.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        color = notebookColors.danger,
                    )
                }
                developmentNotice(idea)?.let {
                    NotebookText(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
                }
                idea.progress?.takeIf { it.stage == DevelopmentStage.Testing }?.let { progress ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (check in progress.checks) ManualCheckRow(check) { onCheck(check.text, !check.done) }
                    }
                    NotebookText(
                        "Si algo falla, díselo a Claude en la conversación.",
                        role = TextRole.Small, color = notebookColors.secondary,
                    )
                }
                idea.answer?.let { AnswerText(it.text) }
                EditorError(error)
                if (submission != null) NotebookText("Enviada el ${shortDate(submission.sentAt)}.", color = notebookColors.secondary)
                if (sendable) {
                    NotebookText(
                        if (again) "Si la envías de nuevo, Claude iniciará otro desarrollo y volverá a consumir tu suscripción."
                        else "Claude empezará a trabajar en ella en la nube.",
                        color = notebookColors.secondary,
                    )
                }
                FlowRow(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (idea.needsUser) NotebookButton("Completar", onComplete, style = ActionStyle.Secondary, icon = Glyph.Check)
                    if (sendable) {
                        if (connected) {
                            NotebookButton(
                                if (again) "Enviar de nuevo" else "Enviar",
                                { development?.send(idea.id, confirmed = again); onClose() },
                                style = if (submission == null) ActionStyle.Primary else ActionStyle.Secondary, icon = Glyph.Send,
                            )
                        } else {
                            NotebookButton("Conexión", onConnection, style = ActionStyle.Secondary, icon = Glyph.Link)
                        }
                    }
                    if (submission != null && openConversation != null) {
                        val label = if (idea.answer == null) "Ver en Claude" else "Responder en Claude"
                        NotebookButton(label, { openConversation(submission.conversationUrl) })
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerText(text: String) {
    Column(
        Modifier.fillMaxWidth().clip(ControlShape).background(notebookColors.well).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        NotebookText("Respuesta de Claude", role = TextRole.Action)
        NotebookText(text)
    }
}

@Composable
private fun ManualCheckRow(check: ManualCheck, onToggle: () -> Unit) {
    val colors = notebookColors
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    Row(
        Modifier.fillMaxWidth().clip(ControlShape).background(colors.well)
            .then(if (focused) Modifier.border(2.dp, colors.focus, ControlShape) else Modifier)
            .toggleable(check.done, interactions, indication = null, role = Role.Checkbox) { onToggle() }
            .pointerHoverIcon(PointerIcon.Hand).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val shape = RoundedCornerShape(6.dp)
        Box(
            Modifier.size(22.dp).clip(shape).background(if (check.done) colors.brand else colors.panel)
                .border(1.5.dp, if (check.done) colors.brand else colors.fieldLine, shape),
            contentAlignment = Alignment.Center,
        ) { if (check.done) Mark(Glyph.Check, colors.onBrand, Modifier.size(16.dp)) }
        NotebookText(check.text, Modifier.weight(1f), color = if (check.done) colors.secondary else colors.text)
    }
}

/** What waits for the user, above the list; it leads to those ideas. */
@Composable
internal fun WaitingRow(summary: String, enabled: Boolean, onOpen: () -> Unit) {
    val ink = notebookColors.unfinished
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth().clip(shape).background(ink.surface).actionRow(enabled, "Ver las ideas enviadas", shape, onOpen)
            .heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Mark(Glyph.Bell, ink.text)
        NotebookText(summary, Modifier.weight(1f), role = TextRole.Action, color = ink.text)
        Mark(Glyph.Forward, ink.text)
    }
}

/** Shown over the list while an idea is on its way: sending closes the screen of the idea. */
@Composable
internal fun SendingRow() {
    val ink = notebookColors.development
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(notebookColors.panel)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Mascot(MascotMood.Sending, Modifier.size(56.dp))
        NotebookText("Doblez está enviando tu idea…", Modifier.weight(1f), role = TextRole.Action, color = ink.text)
    }
}

/** Asked after saving a new idea; it is already stored whatever the answer. */
@Composable
internal fun DevelopmentOffer(title: String, onSend: () -> Unit, onLater: () -> Unit) {
    NotebookDialog(
        "Idea guardada", title, onLater,
        content = {
            NotebookText(
                "¿La enviamos a desarrollo? Si prefieres esperar, podrás hacerlo desde la lista.",
                color = notebookColors.secondary,
            )
        },
    ) {
        NotebookButton("Más tarde", onLater, style = ActionStyle.Quiet)
        NotebookButton("Enviar a desarrollo", onSend, icon = Glyph.Send)
    }
}

@Composable
internal fun NotebookDialog(
    title: String,
    subject: String,
    onDismiss: () -> Unit,
    icon: Glyph = Glyph.Send,
    closeButton: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
    buttons: @Composable FlowRowScope.() -> Unit,
) {
    val colors = notebookColors
    Dialog(onDismiss, DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.padding(20.dp).widthIn(max = 460.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp))
                .background(colors.panel).verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(
                    Modifier.size(44.dp).clip(ControlShape).background(colors.brandSubtle),
                    contentAlignment = Alignment.Center,
                ) { Mark(icon, colors.brandText) }
                Column(Modifier.weight(1f)) {
                    NotebookText(title, Modifier.semantics { heading() }, role = TextRole.Brand)
                    NotebookText(subject, role = TextRole.Small, color = colors.secondary, maxLines = 2)
                }
                if (closeButton) IconAction(Glyph.Close, "Cerrar", onDismiss)
            }
            content()
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = buttons,
            )
        }
    }
}
