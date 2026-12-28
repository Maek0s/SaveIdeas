package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.Proposal
import com.maek0s.saveideas.application.proposalNotes
import com.maek0s.saveideas.domain.ClaudeAnswer
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.categoriesFromTitle
import com.maek0s.saveideas.domain.freeTitle
import com.maek0s.saveideas.domain.ideaWithTitle
import com.maek0s.saveideas.domain.projectFromTitle
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class IdeaImprovementsTest {
    private val idea = Idea("a", "Luz de otoño", "", favorite = false, createdAt = 1, updatedAt = 1)

    @Test
    fun aTitleIsTakenWhateverItsCaseAccentsAndSpaces() {
        val song = idea.copy(title = "Canción de otoño")
        assertEquals(song, ideaWithTitle("  CANCION  de OTOÑO ", listOf(song), exceptId = null))
        assertNull(ideaWithTitle("Canción de otono", listOf(song), exceptId = null))
        assertNull(ideaWithTitle("Luz de otoño", listOf(idea), exceptId = "a"))
        assertNull(ideaWithTitle(" ", listOf(idea.copy(title = "")), exceptId = null))
    }

    @Test
    fun theReplacementIsTheFirstFreeNumberAndFits() {
        val ideas = listOf(idea, idea.copy(id = "b", title = "Luz de otoño (2)"))
        assertEquals("Luz de otoño (3)", freeTitle("Luz de otoño", ideas, exceptId = null))
        assertEquals(140, freeTitle("a".repeat(140), ideas, exceptId = null).length)
    }

    @Test
    fun aWordOfTheTitleChoosesTheOnlyProjectThatHasIt() {
        val projects = listOf(IdeaProject("1", "Gestor Servicios"), IdeaProject("2", "SaveIdeas"), IdeaProject("3", "App de recetas"))
        assertEquals("1", projectFromTitle("Arreglar el gestor", projects)?.id)
        assertEquals("2", projectFromTitle("Mejoras save ideas", projects)?.id)
        assertNull(projectFromTitle("Una app de gastos", projects))
        assertNull(projectFromTitle("Servicio web", projects + IdeaProject("4", "Otro servicio")))
    }

    @Test
    fun aWordOfTheTitleAddsItsCategories() {
        val categories = listOf(IdeaCategory("1", "Mejoras"), IdeaCategory("2", "Vídeo"))
        assertEquals(listOf("1"), categoriesFromTitle("Mejora del inicio", categories).map { it.id })
        assertEquals(listOf("2"), categoriesFromTitle("Un VIDEO corto", categories).map { it.id })
    }

    @Test
    fun aCompletedIdeaCannotBeMarkedAsFavorite() = runTest {
        val notebook = IdeaNotebook(MemoryRepository())
        val id = notebook.save(IdeaDraft("Luz", ""), null).idea.id
        notebook.complete(id)
        assertEquals(false, notebook.toggleFavorite(id).ideas.single().favorite)
    }

    @Test
    fun theAnswerIsReadFromItsPartOfTheDescription() {
        val notes = proposalNotes("## Respuesta de Claude\nHay **dos** formas.\n- Una\n\n## Otra\nNo")
        assertEquals("Hay dos formas.\n- Una", notes.answer)
        assertNull(proposalNotes("## Probar a mano\n- Abrir").answer)
    }

    @Test
    fun theAnswerStaysWhenTheIdeaIsCompleted() = runTest {
        val disk = FakeFileSystem()
        var now = 10L
        val notebook = IdeaNotebook(JsonIdeaRepository("/notebook".toPath(), disk)) { now }
        val id = notebook.save(IdeaDraft("Luz", ""), null).idea.id
        notebook.recordSubmission(id, "https://claude.ai/code/x")
        now = 20L
        val url = "https://github.com/a/b/pull/1"
        notebook.followProposals(listOf(Proposal(id, url, open = false, mergedAt = 15L, answer = "Sí")))

        val stored = IdeaNotebook(JsonIdeaRepository("/notebook".toPath(), disk)).load().ideas.single()
        assertEquals(ClaudeAnswer("Sí", url, 20L), stored.answer)
        assertEquals(20L, stored.completion?.completedAt)
    }
}
