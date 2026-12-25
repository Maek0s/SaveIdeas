package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.application.mayHaveArrived
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaSubmission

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

/**
 * The "Desarrollo" part of the editor; [idea] is null until it has been saved. A completed idea cannot be sent, so
 * it only keeps the link to its conversation.
 */
@Composable
internal fun DevelopmentSection(
    idea: Idea?,
    development: IdeaDevelopment,
    enabled: Boolean,
    onConnection: () -> Unit,
    onSend: () -> Unit,
    onResend: () -> Unit,
    openConversation: (String) -> Unit,
) {
    val submission = idea?.submission
    if (idea?.completion != null) {
        if (submission != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                NotebookDivider()
                NotebookText("Desarrollo", role = TextRole.Action)
                SentIdea(submission, enabled, openConversation)
            }
        }
        return
    }
    val deliveries by development.deliveries.collectAsState()
    val delivery = idea?.let { deliveries[it.id] }
    val unconfirmed = idea?.unconfirmedSendAt != null
    val button = sendButton(submission != null, unconfirmed, delivery)
    val failure = visibleFailure(unconfirmed, delivery)

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        NotebookDivider()
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            NotebookText("Desarrollo", role = TextRole.Action)
            NotebookButton("Conexión", onConnection, enabled = enabled, style = ActionStyle.Quiet)
        }
        if (button == SendButton.Sending) {
            NotebookButton("Enviando…", {}, enabled = false, style = ActionStyle.Secondary)
        } else if (submission != null) {
            SentIdea(submission, enabled, openConversation) {
                NotebookButton("Enviar de nuevo", onResend, enabled = enabled, style = ActionStyle.Quiet)
            }
        } else if (button == SendButton.Resend) {
            NotebookButton("Enviar de nuevo", onResend, enabled = enabled, style = ActionStyle.Secondary)
        } else {
            NotebookButton("Enviar a desarrollo", onSend, enabled = enabled, style = ActionStyle.Secondary)
        }
        if (failure != null) {
            NotebookText(
                failure.message,
                Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                color = notebookColors.danger,
            )
        }
    }
}

/** When the idea was sent and its conversation, followed by any other [actions]. */
@Composable
private fun SentIdea(
    submission: IdeaSubmission,
    enabled: Boolean,
    openConversation: (String) -> Unit,
    actions: @Composable () -> Unit = {},
) {
    NotebookText("Enviada el ${shortDate(submission.sentAt)}")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        NotebookButton(
            "Ver en Claude", { openConversation(submission.conversationUrl) },
            enabled = enabled, style = ActionStyle.Secondary,
        )
        actions()
    }
}
