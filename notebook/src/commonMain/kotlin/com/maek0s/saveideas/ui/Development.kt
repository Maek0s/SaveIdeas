package com.maek0s.saveideas.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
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
import com.maek0s.saveideas.domain.Idea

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

/** Whether saving an idea ends by offering to send it. */
internal fun offersDevelopment(new: Boolean, unfinished: Boolean, connected: Boolean): Boolean =
    new && !unfinished && connected

/** Whether [idea] has the button of its development in the list: it can be sent, or it already was. */
internal fun showsDevelopment(idea: Idea, connected: Boolean, delivery: Delivery?): Boolean = when {
    idea.submission != null -> true
    idea.completion != null -> false
    idea.unconfirmedSendAt != null || delivery != null -> true
    else -> connected && !idea.unfinished
}

/** The development of an idea of the list: sends it, says how that went and leads to its conversation. */
@Composable
internal fun DevelopmentDialog(
    idea: Idea,
    development: IdeaDevelopment,
    onConnection: () -> Unit,
    openConversation: (String) -> Unit,
    onClose: () -> Unit,
) {
    val deliveries by development.deliveries.collectAsState()
    val connected = development.settings.address.collectAsState().value != null
    val submission = idea.submission
    val unconfirmed = idea.unconfirmedSendAt != null
    val delivery = deliveries[idea.id]
    val button = sendButton(submission != null, unconfirmed, delivery)
    val failure = visibleFailure(unconfirmed, delivery)
    val again = button == SendButton.Resend
    NotebookDialog(
        when {
            button == SendButton.Sending -> "Enviando a desarrollo…"
            submission != null -> "En desarrollo"
            else -> "¿Enviar a desarrollo?"
        },
        idea.title, onClose, closeButton = true,
        content = {
            if (failure != null) {
                NotebookText(
                    failure.message, Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    color = notebookColors.danger,
                )
            }
            if (submission != null) NotebookText("Enviada el ${shortDate(submission.sentAt)}.", color = notebookColors.secondary)
            if (idea.completion == null && button != SendButton.Sending) {
                NotebookText(
                    if (again) "Si la envías de nuevo, Claude iniciará otro desarrollo y volverá a consumir tu suscripción."
                    else "Claude empezará a trabajar en ella en la nube.",
                    color = notebookColors.secondary,
                )
            }
        },
    ) {
        if (idea.completion == null && button != SendButton.Sending) {
            if (connected) {
                NotebookButton(
                    if (again) "Enviar de nuevo" else "Enviar",
                    { development.send(idea.id, confirmed = again); onClose() },
                    style = if (submission == null) ActionStyle.Primary else ActionStyle.Secondary, icon = Glyph.Send,
                )
            } else {
                NotebookButton("Conexión", onConnection, style = ActionStyle.Secondary, icon = Glyph.Link)
            }
        }
        if (submission != null) NotebookButton("Ver en Claude", { openConversation(submission.conversationUrl) })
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
