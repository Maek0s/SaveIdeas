package com.maek0s.saveideas

import com.maek0s.saveideas.application.CONNECTOR_TEXT_LIMIT
import com.maek0s.saveideas.application.ConnectorSettings
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.IdeaConnector
import com.maek0s.saveideas.application.IdeaDevelopment
import com.maek0s.saveideas.application.IdeaForConnector
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.application.SendRejected
import com.maek0s.saveideas.application.asText
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.NotebookContents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val URL = "https://claude.ai/code/session_prueba"

@OptIn(ExperimentalCoroutinesApi::class)
class IdeaDevelopmentTest {
    private object NoSettings : ConnectorSettings {
        override val address = MutableStateFlow<String?>(null)
        override suspend fun save(address: String, key: String) = Unit
        override suspend fun clear() = Unit
    }

    private class FailingRepository(private val memory: IdeaRepository = MemoryRepository()) : IdeaRepository by memory {
        var failing = false
        override suspend fun replace(contents: NotebookContents) {
            check(!failing) { "disco lleno" }
            memory.replace(contents)
        }
    }

    private fun notebook(repository: IdeaRepository = MemoryRepository()) = IdeaNotebook(repository) { 10L }

    @Test
    fun writesTheIdeaInTheFormatThatClaudeExpects() {
        val idea = IdeaForConnector("id-1", "Luz", "Primera línea\nSegunda", listOf("App", "Vídeo"), "Recetario")
        assertEquals(
            "ID: id-1\nTítulo: Luz\nProyecto: Recetario\nCategorías: App, Vídeo\n\nDetalles:\nPrimera línea\nSegunda",
            idea.asText(),
        )
        assertEquals(
            "ID: id-1\nTítulo: Luz\nProyecto: Sin proyecto\nCategorías: Ninguna\n\nDetalles:\n",
            idea.copy(details = "", categoryNames = emptyList(), projectName = null).asText(),
        )
    }

    @Test
    fun sendsNamesInsteadOfIdsAndSavesTheConversation() = runTest {
        val notebook = notebook()
        val category = notebook.createCategory("App")
        val project = notebook.createProject("Recetario")
        val idea = notebook.save(IdeaDraft("Luz", "Detalle", listOf(category.id), project.id), null).single()
        val sent = mutableListOf<IdeaForConnector>()
        val development = IdeaDevelopment(notebook, { sent += it; URL }, NoSettings, this)

        development.send(idea.id)
        runCurrent()

        assertEquals(listOf(IdeaForConnector(idea.id, "Luz", "Detalle", listOf("App"), "Recetario")), sent)
        assertEquals(IdeaSubmission(URL, 10L), notebook.load().ideas.single().submission)
        assertTrue(development.deliveries.value.isEmpty())
    }

    @Test
    fun sendsOnlyOnceWhileTheFirstDeliveryIsPending() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val answer = CompletableDeferred<String>()
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; answer.await() }, NoSettings, this)

        repeat(3) { development.send(idea.id) }
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Sending), development.deliveries.value)
        runCurrent()
        development.send(idea.id)
        runCurrent()

        assertEquals(1, calls)
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Sending), development.deliveries.value)
        answer.complete(URL)
    }

    @Test
    fun keepsAnEditMadeWhileSending() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val answer = CompletableDeferred<String>()
        val development = IdeaDevelopment(notebook, { answer.await() }, NoSettings, this)

        development.send(idea.id)
        runCurrent()
        notebook.save(IdeaDraft("Luz de otoño", ""), idea.id)
        answer.complete(URL)
        runCurrent()

        val stored = notebook.load().ideas.single()
        assertEquals("Luz de otoño", stored.title)
        assertEquals(IdeaSubmission(URL, 10L), stored.submission)
    }

    @Test
    fun keepsTheIdeaAndReportsTheFailure() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", "Detalle"), null).single()
        var offline = true
        val connector = IdeaConnector { if (offline) throw SendRejected(SendFailure.Offline) else URL }
        val development = IdeaDevelopment(notebook, connector, NoSettings, this)

        development.send(idea.id)
        runCurrent()
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.Offline)), development.deliveries.value)
        assertEquals(listOf(idea), notebook.load().ideas)

        offline = false
        development.send(idea.id)
        runCurrent()
        assertTrue(development.deliveries.value.isEmpty())
        assertEquals(IdeaSubmission(URL, 10L), notebook.load().ideas.single().submission)
    }

    @Test
    fun marksTheIdeaAsUnconfirmedBeforeCallingTheConnector() = runTest {
        val repository = MemoryRepository()
        var clock = 10L
        val notebook = IdeaNotebook(repository) { clock }
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        clock = 20L
        var storedWhenCalled: Idea? = null
        val development = IdeaDevelopment(notebook, { storedWhenCalled = repository.load().ideas.single(); URL }, NoSettings, this)

        development.send(idea.id)
        runCurrent()

        assertEquals(idea.copy(unconfirmedSendAt = 20L), storedWhenCalled)
    }

    @Test
    fun doesNotSendWhenTheUnconfirmedSendCannotBeSaved() = runTest {
        val repository = FailingRepository()
        val notebook = notebook(repository)
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; URL }, NoSettings, this)

        repository.failing = true
        development.send(idea.id)
        runCurrent()

        assertEquals(0, calls)
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.NotSaved)), development.deliveries.value)

        repository.failing = false
        development.send(idea.id)
        runCurrent()
        assertEquals(1, calls)
    }

    @Test
    fun savesTheLinkAndClearsTheMarkBeforeTheDeliveryEnds() = runTest {
        val repository = MemoryRepository()
        val notebook = notebook(repository)
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val answer = CompletableDeferred<String>()
        val development = IdeaDevelopment(notebook, { answer.await() }, NoSettings, this)
        val storedWithoutDelivery = mutableListOf<Idea>()

        development.send(idea.id)
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            development.deliveries.collect { if (idea.id !in it) storedWithoutDelivery += repository.load().ideas.single() }
        }
        runCurrent()
        answer.complete(URL)
        runCurrent()

        assertEquals(listOf(idea.copy(submission = IdeaSubmission(URL, 10L))), storedWithoutDelivery)
    }

    @Test
    fun asksForConfirmationAfterReopeningWhenTheResultIsUnknown() = runTest {
        val repository = MemoryRepository()
        val notebook = notebook(repository)
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val development = IdeaDevelopment(notebook, { throw SendRejected(SendFailure.Unknown) }, NoSettings, this)
        development.send(idea.id)
        runCurrent()

        val reopenedNotebook = notebook(repository).also { it.load() }
        var calls = 0
        val reopened = IdeaDevelopment(reopenedNotebook, { calls++; URL }, NoSettings, this)
        reopened.send(idea.id)
        runCurrent()
        assertEquals(0, calls)
        assertTrue(reopened.deliveries.value.isEmpty())

        reopened.send(idea.id, confirmed = true)
        runCurrent()
        assertEquals(1, calls)
        assertEquals(idea.copy(submission = IdeaSubmission(URL, 10L)), repository.load().ideas.single())
    }

    @Test
    fun remembersASendThatWasInterruptedByClosingTheApp() = runTest {
        val repository = MemoryRepository()
        val notebook = notebook(repository)
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val answer = CompletableDeferred<String>()
        IdeaDevelopment(notebook, { answer.await() }, NoSettings, backgroundScope).send(idea.id)
        runCurrent()

        val reopenedNotebook = notebook(repository)
        assertEquals(10L, reopenedNotebook.load().ideas.single().unconfirmedSendAt)
        var calls = 0
        IdeaDevelopment(reopenedNotebook, { calls++; URL }, NoSettings, this).send(idea.id)
        runCurrent()
        assertEquals(0, calls)
    }

    @Test
    fun keepsAskingForConfirmationWhenALaterSendIsRejected() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        var failure = SendFailure.Unknown
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; throw SendRejected(failure) }, NoSettings, this)

        development.send(idea.id)
        runCurrent()
        development.send(idea.id)
        runCurrent()
        assertEquals(1, calls)

        clock = 20L
        failure = SendFailure.Offline
        development.send(idea.id, confirmed = true)
        runCurrent()
        assertEquals(2, calls)
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.Offline)), development.deliveries.value)
        assertEquals(10L, notebook.load().ideas.single().unconfirmedSendAt)

        development.send(idea.id)
        runCurrent()
        assertEquals(2, calls)
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.Offline)), development.deliveries.value)
    }

    @Test
    fun keepsTheMarkWhenItCannotBeRestored() = runTest {
        val repository = FailingRepository()
        val notebook = notebook(repository)
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        var calls = 0
        val connector = IdeaConnector {
            calls++
            repository.failing = true
            throw SendRejected(SendFailure.Offline)
        }
        val development = IdeaDevelopment(notebook, connector, NoSettings, this)

        development.send(idea.id)
        runCurrent()
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.Offline)), development.deliveries.value)
        assertEquals(10L, notebook.load().ideas.single().unconfirmedSendAt)

        repository.failing = false
        development.send(idea.id)
        runCurrent()
        assertEquals(1, calls)
    }

    @Test
    fun onlySendsAnIdeaAgainWhenConfirmed() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; URL }, NoSettings, this)
        development.send(idea.id)
        runCurrent()

        development.send(idea.id)
        runCurrent()
        assertEquals(1, calls)
        assertTrue(development.deliveries.value.isEmpty())

        development.send(idea.id, confirmed = true)
        runCurrent()
        assertEquals(2, calls)
    }

    @Test
    fun doesNotSendAConfirmedIdeaTwiceWhileItIsPending() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; CompletableDeferred<String>().await() }, NoSettings, backgroundScope)

        repeat(2) { development.send(idea.id, confirmed = true) }
        runCurrent()
        development.send(idea.id, confirmed = true)
        runCurrent()

        assertEquals(1, calls)
    }

    @Test
    fun doesNotSendAnIdeaDeletedBeforeItIsMarked() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; URL }, NoSettings, this)

        development.send(idea.id)
        notebook.delete(idea.id)
        runCurrent()

        assertEquals(0, calls)
        assertTrue(development.deliveries.value.isEmpty())
    }

    @Test
    fun doesNotSendACompletedIdea() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; throw SendRejected(SendFailure.Offline) }, NoSettings, this)
        development.send(idea.id)
        runCurrent()
        val completed = notebook.complete(idea.id)

        development.send(idea.id, confirmed = true)
        runCurrent()

        assertEquals(1, calls)
        assertEquals(completed, notebook.load())
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.Offline)), development.deliveries.value)
    }

    @Test
    fun doesNotSendAnIdeaCompletedBeforeItIsMarked() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val unconfirmed = notebook.save(IdeaDraft("Sombra", ""), null).last()
        notebook.setUnconfirmedSend(unconfirmed.id)
        clock = 20L
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; URL }, NoSettings, this)

        development.send(idea.id)
        development.send(unconfirmed.id, confirmed = true)
        notebook.complete(idea.id)
        val completed = notebook.complete(unconfirmed.id)
        runCurrent()

        assertEquals(0, calls)
        assertEquals(completed, notebook.load())
        assertEquals(10L, completed.ideas.last().unconfirmedSendAt)
        assertTrue(development.deliveries.value.isEmpty())
    }

    @Test
    fun treatsAnUnexpectedErrorAsUnknown() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val development = IdeaDevelopment(notebook, { error("respuesta rara") }, NoSettings, this)

        development.send(idea.id)
        runCurrent()

        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.Unknown)), development.deliveries.value)
    }

    @Test
    fun refusesATextOverTheLimitWithoutCallingTheConnector() = runTest {
        val notebook = notebook()
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val room = CONNECTOR_TEXT_LIMIT - IdeaForConnector(idea.id, "Luz", "", emptyList()).asText().length
        var calls = 0
        val development = IdeaDevelopment(notebook, { calls++; URL }, NoSettings, this)

        notebook.save(IdeaDraft("Luz", "a".repeat(room + 1)), idea.id)
        development.send(idea.id)
        runCurrent()
        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.TooLong)), development.deliveries.value)
        assertNull(notebook.load().ideas.single().unconfirmedSendAt)
        assertEquals(0, calls)

        notebook.save(IdeaDraft("Luz", "a".repeat(room)), idea.id)
        development.send(idea.id)
        runCurrent()
        assertEquals(1, calls)
        assertTrue(development.deliveries.value.isEmpty())
    }

    @Test
    fun saysThatClaudeReceivedTheIdeaWhenTheLinkCannotBeSaved() = runTest {
        val repository = FailingRepository()
        val notebook = notebook(repository)
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val development = IdeaDevelopment(notebook, { repository.failing = true; URL }, NoSettings, this)

        development.send(idea.id)
        runCurrent()

        assertEquals(mapOf<String, Delivery>(idea.id to Delivery.Failed(SendFailure.LinkNotSaved)), development.deliveries.value)
        assertEquals(10L, notebook.load().ideas.single().unconfirmedSendAt)
    }

    @Test
    fun ignoresTheResultOfADeletedIdea() = runTest {
        val notebook = notebook()
        val delivered = notebook.save(IdeaDraft("Luz", ""), null).single()
        val failed = notebook.save(IdeaDraft("Sombra", ""), null).last()
        val answers = mapOf(delivered.id to CompletableDeferred<String>(), failed.id to CompletableDeferred())
        val development = IdeaDevelopment(notebook, { answers.getValue(it.id).await() }, NoSettings, this)

        development.send(delivered.id)
        development.send(failed.id)
        runCurrent()
        notebook.delete(delivered.id)
        notebook.delete(failed.id)
        answers.getValue(delivered.id).complete(URL)
        answers.getValue(failed.id).completeExceptionally(SendRejected(SendFailure.Offline))
        runCurrent()

        assertTrue(notebook.load().ideas.isEmpty())
        assertTrue(development.deliveries.value.isEmpty())
    }

    @Test
    fun doesNotSendAnIdeaThatDoesNotExist() = runTest {
        var calls = 0
        val development = IdeaDevelopment(notebook(), { calls++; URL }, NoSettings, this)

        development.send("missing")
        runCurrent()

        assertEquals(0, calls)
        assertTrue(development.deliveries.value.isEmpty())
    }
}
