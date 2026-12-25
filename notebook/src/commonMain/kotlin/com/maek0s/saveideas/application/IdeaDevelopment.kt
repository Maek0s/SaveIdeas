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

/** Sends ideas to development; [scope] must outlive the screen that asks for it. */
class IdeaDevelopment(
    private val notebook: IdeaNotebook,
    private val connector: IdeaConnector,
    val settings: ConnectorSettings,
    private val scope: CoroutineScope,
) {
    private val state = MutableStateFlow<Map<String, Delivery>>(emptyMap())

    /** Pending and failed deliveries by idea id; a delivered idea leaves the map. */
    val deliveries = state.asStateFlow()

    fun send(ideaId: String) {
        val contents = notebook.contents.value ?: return
        val idea = contents.ideas.find { it.id == ideaId } ?: return
        if (state.getAndUpdate { it + (ideaId to Delivery.Sending) }[ideaId] == Delivery.Sending) return
        val request = idea.forConnector(contents)
        scope.launch {
            val failure = deliver(request)
            val deleted = notebook.contents.value?.ideas?.none { it.id == ideaId } == true
            state.update {
                if (failure == null || deleted) it - ideaId else it + (ideaId to Delivery.Failed(failure))
            }
        }
    }

    /** Null when the idea was handed over and its link saved. */
    private suspend fun deliver(idea: IdeaForConnector): SendFailure? {
        if (idea.asText().length > CONNECTOR_TEXT_LIMIT) return SendFailure.TooLong
        val conversationUrl = try {
            connector.send(idea)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rejected: SendRejected) {
            return rejected.failure
        } catch (_: Exception) {
            return SendFailure.Unknown
        }
        return try {
            notebook.recordSubmission(idea.id, conversationUrl)
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            SendFailure.LinkNotSaved
        }
    }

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
