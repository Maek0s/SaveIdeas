package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.NotebookContents
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Delivery {
    data object Sending : Delivery
    data class Failed(val failure: SendFailure) : Delivery
}

/** Whether Claude may have received the idea although its conversation is not known. */
internal fun Delivery?.mayHaveArrived(): Boolean =
    this is Delivery.Failed && (failure == SendFailure.Unknown || failure == SendFailure.LinkNotSaved)

/** Sends ideas to development; [scope] must outlive the screen that asks for it. */
class IdeaDevelopment(
    private val notebook: IdeaNotebook,
    private val connector: IdeaConnector,
    val settings: ConnectorSettings,
    private val scope: CoroutineScope,
    /** Null where accepted changes are not looked up. */
    val proposals: ProposalCheck? = null,
) {
    private val state = MutableStateFlow<Map<String, Delivery>>(emptyMap())

    /** Pending and failed deliveries by idea id; a delivered idea leaves the map. */
    val deliveries = state.asStateFlow()

    /**
     * Completed ideas are not sent. Without [confirmed], an idea that Claude has or may have received is not
     * sent again.
     */
    fun send(ideaId: String, confirmed: Boolean = false) {
        // Claimed before reading the notebook, so the result of an earlier send is already stored there.
        val previous = state.getAndUpdate { it + (ideaId to Delivery.Sending) }[ideaId]
        if (previous == Delivery.Sending) return
        val contents = notebook.contents.value
        val idea = contents?.ideas?.find { it.id == ideaId }
        if (idea == null || idea.completion != null || !confirmed && (idea.mayHaveArrived() || previous.mayHaveArrived())) {
            state.update { if (previous == null) it - ideaId else it + (ideaId to previous) }
            return
        }
        val request = idea.forConnector(contents)
        scope.launch {
            val failure = deliver(request, idea.unconfirmedSendAt)
            val deleted = notebook.contents.value?.ideas?.none { it.id == ideaId } == true
            state.update {
                if (failure == null || deleted) it - ideaId else it + (ideaId to Delivery.Failed(failure))
            }
        }
    }

    /** Null when the idea was handed over and its link saved, or when it was deleted or completed before being sent. */
    private suspend fun deliver(idea: IdeaForConnector, earlierUnconfirmedSendAt: Long?): SendFailure? {
        if (idea.asText().length > CONNECTOR_TEXT_LIMIT) return SendFailure.TooLong
        // Stored before sending: if the app dies meanwhile, the next send still asks for confirmation.
        val marked = savedOrNull { notebook.setUnconfirmedSend(idea.id) } ?: return SendFailure.NotSaved
        val stored = marked.ideas.find { it.id == idea.id } ?: return null
        if (stored.completion != null) {
            savedOrNull { notebook.setUnconfirmedSend(idea.id, earlierUnconfirmedSendAt) }
            return null
        }
        val conversationUrl = try {
            connector.send(idea)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rejected: SendRejected) {
            if (rejected.failure != SendFailure.Unknown) {
                // If this cannot be saved the mark stays, and asking for confirmation is the safe side.
                savedOrNull { notebook.setUnconfirmedSend(idea.id, earlierUnconfirmedSendAt) }
            }
            return rejected.failure
        } catch (_: Exception) {
            return SendFailure.Unknown
        }
        val recorded = savedOrNull { notebook.recordSubmission(idea.id, conversationUrl) }
        return if (recorded == null) SendFailure.LinkNotSaved else null
    }

    private suspend fun savedOrNull(change: suspend () -> NotebookContents): NotebookContents? = try {
        change()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    private fun Idea.mayHaveArrived() = submission != null || unconfirmedSendAt != null

    private fun Idea.forConnector(contents: NotebookContents): IdeaForConnector {
        val categoryNames = contents.categories.associate { it.id to it.name }
        return IdeaForConnector(
            id = id,
            title = title,
            details = details,
            categoryNames = categoryIds.mapNotNull(categoryNames::get),
            projectName = contents.projects.find { it.id == projectId }?.name,
        )
    }
}
