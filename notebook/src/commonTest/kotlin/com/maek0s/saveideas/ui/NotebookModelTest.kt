package com.maek0s.saveideas.ui

import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.domain.IdeaDraft
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
