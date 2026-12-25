package com.maek0s.saveideas.ui

import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.NotebookContents
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class NotebookModelTest {
    @Test
    fun savingReturnsTheStoredIdea() = runTest {
        val notebook = IdeaNotebook(MemoryRepository())
        val first = notebook.save(IdeaDraft("Primera", ""), null).last()
        notebook.save(IdeaDraft("Segunda", ""), null)
        val model = NotebookModel(notebook)

        val added = assertNotNull(model.save(IdeaDraft(" Nueva ", ""), null))
        assertEquals("Nueva", added.title)
        assertEquals(notebook.contents.value?.ideas?.get(2), added)

        val edited = assertNotNull(model.save(IdeaDraft("Primera revisada", ""), first.id))
        assertEquals(first.id, edited.id)
        assertEquals("Primera revisada", edited.title)

        assertNull(model.save(IdeaDraft("  ", ""), null))
        assertNotNull(model.state.value.error)
    }

    @Test
    fun completesAndReopensAnIdea() = runTest {
        val repository = UnreliableRepository()
        val notebook = IdeaNotebook(repository) { 5_000 }
        val id = notebook.save(IdeaDraft("Idea", ""), null).single().id
        val model = NotebookModel(notebook)
        fun stored() = notebook.contents.value?.ideas?.single()

        val pending = assertNotNull(stored())
        repository.failing = true
        assertFalse(model.complete(id))
        assertEquals("No se pudo completar la idea. Vuelve a intentarlo.", model.state.value.error)
        assertEquals(pending, stored())

        repository.failing = false
        assertTrue(model.complete(id))
        assertNull(model.state.value.error)
        val completed = assertNotNull(stored())
        assertEquals(IdeaCompletion(5_000), completed.completion)

        repository.failing = true
        assertFalse(model.reopen(id))
        assertEquals("No se pudo recuperar la idea. Vuelve a intentarlo.", model.state.value.error)
        assertEquals(completed, stored())

        repository.failing = false
        assertTrue(model.reopen(id))
        assertNull(model.state.value.error)
        assertNull(stored()?.completion)
    }

    @Test
    fun showsWhenAnIdeaWasCompleted() {
        val edited = 1_000_000_000_000
        val completedAt = 1_700_000_000_000
        val pending = Idea("id", "Idea", "", favorite = false, createdAt = edited, updatedAt = edited)
        val byHand = IdeaCompletion(completedAt)
        val byProposal = IdeaCompletion(completedAt, "https://github.com/usuario/proyecto/pull/1")
        val completedOn = "Completada el ${shortDate(completedAt)}"

        assertEquals(shortDate(edited), ideaDate(pending))
        assertEquals(completedOn, ideaDate(pending.copy(completion = byHand)))
        assertEquals(completedOn, ideaDate(pending.copy(completion = byProposal)))
        assertEquals(completedOn, completionText(byHand))
        assertEquals("$completedOn · Cambios aceptados en GitHub", completionText(byProposal))
    }

    @Test
    fun offersToSendOrResendDependingOnWhatIsKnown() {
        assertEquals(SendButton.Send, sendButton(sent = false, unconfirmed = false, delivery = null))
        assertEquals(SendButton.Resend, sendButton(sent = true, unconfirmed = false, delivery = null))
        assertEquals(SendButton.Sending, sendButton(sent = false, unconfirmed = false, delivery = Delivery.Sending))
        assertEquals(SendButton.Sending, sendButton(sent = true, unconfirmed = false, delivery = Delivery.Sending))
        for (failure in SendFailure.entries) {
            val doubtful = failure == SendFailure.Unknown || failure == SendFailure.LinkNotSaved
            assertEquals(
                if (doubtful) SendButton.Resend else SendButton.Send,
                sendButton(sent = false, unconfirmed = false, delivery = Delivery.Failed(failure)),
                failure.name,
            )
            assertEquals(SendButton.Resend, sendButton(sent = true, unconfirmed = false, delivery = Delivery.Failed(failure)), failure.name)
        }
    }

    @Test
    fun asksBeforeSendingAnIdeaWithAnUnconfirmedSend() {
        assertEquals(SendButton.Resend, sendButton(sent = false, unconfirmed = true, delivery = null))
        assertEquals(SendButton.Sending, sendButton(sent = false, unconfirmed = true, delivery = Delivery.Sending))
        assertEquals(SendFailure.Unknown, visibleFailure(unconfirmed = true, delivery = null))
        assertNull(visibleFailure(unconfirmed = true, delivery = Delivery.Sending))
        assertNull(visibleFailure(unconfirmed = false, delivery = null))
        for (failure in SendFailure.entries) {
            val delivery = Delivery.Failed(failure)
            assertEquals(SendButton.Resend, sendButton(sent = false, unconfirmed = true, delivery = delivery), failure.name)
            assertEquals(failure, visibleFailure(unconfirmed = true, delivery = delivery))
            assertEquals(failure, visibleFailure(unconfirmed = false, delivery = delivery))
        }
    }

    @Test
    fun onlyShowsTheMessagesMeantForTheUser() = runTest {
        assertNull(connectionIssue("No se pudo.") {})
        assertEquals("Revisa la dirección.", connectionIssue("No se pudo.") { throw InvalidConnection("Revisa la dirección.") })
        assertEquals("No se pudo.", connectionIssue("No se pudo.") { throw IllegalStateException("detalle interno") })
        assertFailsWith<CancellationException> { connectionIssue("No se pudo.") { throw CancellationException() } }
    }
}

private class UnreliableRepository(private val stored: IdeaRepository = MemoryRepository()) : IdeaRepository by stored {
    var failing = false

    override suspend fun replace(contents: NotebookContents) {
        check(!failing)
        stored.replace(contents)
    }
}
