package com.maek0s.saveideas.ui

import androidx.compose.runtime.saveable.SaverScope
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.ProjectFilter
import com.maek0s.saveideas.domain.asDraft
import com.maek0s.saveideas.domain.withoutEmptySections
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
        val first = notebook.save(IdeaDraft("Primera", ""), null).idea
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
        val id = notebook.save(IdeaDraft("Idea", ""), null).idea.id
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
    fun onlyTheTextOfTheIdeaHasToBeSaved() {
        val stored = IdeaDraft("Idea", "Detalles", listOf("a", "b"), "proyecto", remindAt = 1_000)

        assertTrue(unsavedChanges(stored.copy(title = "Otra"), stored))
        assertTrue(unsavedChanges(stored.copy(details = ""), stored))
        // An idea from before may have empty sections, which the editor takes away without anyone writing.
        val withEmptySection = stored.copy(details = "Detalles\n\n## \n")
        assertFalse(unsavedChanges(withEmptySection.copy(details = withoutEmptySections(withEmptySection.details)), withEmptySection))
        // The rest is stored as soon as it changes.
        val arranged = listOf(
            stored, stored.copy(categoryIds = listOf("a")), stored.copy(projectId = null),
            stored.copy(remindAt = null), stored.copy(unfinished = true),
        )
        for (draft in arranged) assertFalse(unsavedChanges(draft, stored), "$draft")
    }

    @Test
    fun followsTheIdeaWithoutForgettingWhatTheEditorOpened() {
        val opened = Idea(
            "a", "Luz", "Detalle", favorite = false, createdAt = 1L, updatedAt = 2L, categoryIds = listOf("c"),
            projectId = "p", remindAt = 100L,
        )
        val remote = Idea(
            "a", "Luz remota", "Otro", favorite = true, createdAt = 1L, updatedAt = 3L,
            submission = IdeaSubmission("https://claude.ai/code/session_1", 3L), completion = IdeaCompletion(3L),
        )
        val followed = opened.following(remote)
        // The text the editor compares with stays, and the rest is what comes back if the idea is deleted elsewhere.
        assertEquals(remote.copy(title = opened.title, details = opened.details), followed)
        assertNull(followed.projectId)
        assertNull(followed.remindAt)
        assertEquals(remote.submission, followed.submission)
        assertEquals(remote.completion, followed.completion)
        assertTrue(followed.favorite)

        assertEquals(followed, followed.following(null))
        // The editor may have just moved on to a copy.
        assertEquals(opened, opened.following(remote.copy(id = "b")))
    }

    @Test
    fun theOpenedIdeaSurvivesClosingTheProcess() {
        val opened = Idea(
            "a", "Luz", "Detalle\n\"más\"", favorite = true, createdAt = 1L, updatedAt = 2L, categoryIds = listOf("c"),
            projectId = "p", remindAt = 100L, submission = IdeaSubmission("https://claude.ai/code/session_1", 3L),
            unconfirmedSendAt = 4L, completion = IdeaCompletion(5L), reopenedAt = 6L, legacyTags = listOf("Cine"),
        )
        val saved = assertNotNull(with(IdeaSaver) { SaverScope { true }.save(opened) })
        assertEquals(opened, IdeaSaver.restore(saved))
        assertNull(with(IdeaSaver) { SaverScope { true }.save(null) })
    }

    @Test
    fun completesTheCopyAndNotTheIdeaChangedElsewhere() = runTest {
        val notebook = IdeaNotebook(MemoryRepository()) { 10L }
        val model = NotebookModel(notebook)
        val opened = assertNotNull(model.save(IdeaDraft("Luz", ""), null))
        notebook.applySync { contents -> contents.copy(ideas = contents.ideas.map { it.copy(title = "Luz remota") }) }

        val copy = assertNotNull(model.save(IdeaDraft("Luz propia", ""), opened.id, opened))
        assertNull(model.state.value.error)
        assertTrue(model.complete(copy.id))
        val (original, completed) = assertNotNull(notebook.contents.value).ideas
        assertEquals("Luz remota" to null, original.title to original.completion)
        assertEquals("Luz propia (copia)" to IdeaCompletion(10L), completed.title to completed.completion)
    }

    @Test
    fun deletingAnIdeaDeletedElsewhereSucceeds() = runTest {
        val notebook = IdeaNotebook(MemoryRepository())
        val model = NotebookModel(notebook)
        val idea = assertNotNull(model.save(IdeaDraft("Luz", ""), null))
        notebook.applySync { NotebookContents() }
        assertTrue(model.delete(idea.id))
        assertNull(model.state.value.error)
    }

    @Test
    fun explainsWhyTheListIsEmpty() {
        fun texts(
            searching: Boolean = false,
            favorites: Boolean = false,
            categoryFiltered: Boolean = false,
            project: ProjectFilter = ProjectFilter.All,
            completedView: Boolean = false,
            anyCompleted: Boolean = false,
        ) = emptyNotebookTexts(searching, favorites, categoryFiltered, project, completedView, anyCompleted)
        val project = ProjectFilter.Only("proyecto")
        val nothingHere = "No hay ideas en esta vista"

        assertEquals("Todavía no hay ideas" to "Pulsa Nueva idea para empezar.", texts())
        assertEquals("No tienes ideas pendientes" to "Pulsa Nueva idea para apuntar otra.", texts(anyCompleted = true))
        assertEquals("No hay ideas completadas" to "Abre una idea y pulsa Completar idea.", texts(completedView = true))
        for (filter in listOf(project, ProjectFilter.Unassigned)) {
            assertEquals(nothingHere to "Pulsa Nueva idea para añadir la primera aquí.", texts(project = filter, anyCompleted = true))
        }
        assertEquals(
            nothingHere to "Aquí verás las ideas de este proyecto que completes.",
            texts(project = project, completedView = true),
        )
        assertEquals(
            nothingHere to "Aquí verás las ideas sin proyecto que completes.",
            texts(project = ProjectFilter.Unassigned, completedView = true),
        )
        for (completedView in listOf(false, true)) {
            assertEquals(
                "Aún no tienes favoritas" to "Marca con una estrella las ideas que quieras tener a mano.",
                texts(favorites = true, completedView = completedView),
            )
            assertEquals(
                nothingHere to "Cambia el filtro o asigna esta categoría a una idea.",
                texts(categoryFiltered = true, project = project, favorites = true, completedView = completedView),
            )
            assertEquals(
                "No hay coincidencias" to "Prueba con otro término.",
                texts(searching = true, categoryFiltered = true, project = project, completedView = completedView),
            )
        }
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
