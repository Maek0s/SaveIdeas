package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.Proposal
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.filterIdeas
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class UnfinishedIdeaTest {
    private val disk = FakeFileSystem()
    private val directory = "/notebook".toPath()
    private fun notebook() = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 10L }
    private fun stored() = disk.read(directory / "notebook.json") { readUtf8() }

    @Test
    fun anIdeaCanBeKeptAsUnfinishedAndLaterFinished() = runTest {
        val id = notebook().save(IdeaDraft("Luz", "", unfinished = true), null).idea.id
        assertTrue(notebook().load().ideas.single().unfinished)
        assertTrue(stored().startsWith("""{"schema":6,"""))

        notebook().save(IdeaDraft("Luz", ""), id)
        assertFalse(notebook().load().ideas.single().unfinished)
    }

    @Test
    fun aNotebookWithoutUnfinishedIdeasKeepsThePreviousFormat() = runTest {
        notebook().save(IdeaDraft("Luz", ""), null)
        assertTrue(stored().startsWith("""{"schema":5,"""))
        assertFalse("unfinished" in stored())
    }

    @Test
    fun theStateChangesOnItsOwnWithoutCountingAsAnEdit() = runTest {
        var now = 10L
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { now }
        val idea = notebook.save(IdeaDraft("Luz", "Detalle"), null).idea
        now = 20L
        assertEquals(idea.copy(unfinished = true), notebook.arrange(idea.id) { it.copy(unfinished = true) }.ideas.single())
        // What an editor that was already open saves later does not undo it.
        assertTrue(notebook.save(IdeaDraft("Luz de otoño", "Detalle"), idea.id, idea).idea.unfinished)

        notebook.complete(idea.id)
        assertFalse(notebook.arrange(idea.id) { it.copy(unfinished = true) }.ideas.single().unfinished)
        assertEquals(1, notebook.arrange("otra") { it.copy(unfinished = true) }.ideas.size)
    }

    @Test
    fun whatSurroundsTheTextChangesWithoutCountingAsAnEdit() = runTest {
        val notebook = notebook()
        val project = notebook.createProject("Cine").id
        val category = notebook.createCategory("Rodaje").id
        val idea = notebook.save(IdeaDraft("Luz", "Detalle"), null).idea
        val arranged = notebook.arrange(idea.id) {
            it.copy(title = "Otra", projectId = project, categoryIds = listOf(category, "borrada"), remindAt = 50L, updatedAt = 40L)
        }.ideas.single()
        assertEquals(idea.copy(projectId = project, categoryIds = listOf(category), remindAt = 50L), arranged)
        // A completed idea can still be put in order, but it has no reminder.
        notebook.complete(idea.id)
        val completed = notebook.arrange(idea.id) { it.copy(projectId = null, remindAt = 60L) }.ideas.single()
        assertEquals(null, completed.projectId)
        assertEquals(null, completed.remindAt)
    }

    @Test
    fun completingFinishesTheIdea() = runTest {
        val notebook = notebook()
        val id = notebook.save(IdeaDraft("Luz", "", unfinished = true), null).idea.id
        assertFalse(notebook.complete(id).ideas.single().unfinished)
        // An editor opened before it was completed cannot mark it again.
        assertFalse(notebook.save(IdeaDraft("Luz", "", unfinished = true), id).idea.unfinished)
        assertFalse(notebook.reopen(id).ideas.single().unfinished)
    }

    @Test
    fun anOpenEditorKeepsWhatChangedElsewhere() = runTest {
        val notebook = notebook()
        val opened = notebook.save(IdeaDraft("Luz", ""), null).idea
        notebook.save(IdeaDraft("Luz", "", unfinished = true), opened.id)
        assertTrue(notebook.save(IdeaDraft("Luz de otoño", ""), opened.id, opened).idea.unfinished)

        val again = notebook.load().ideas.single()
        notebook.save(IdeaDraft("Luz de invierno", "", unfinished = true), opened.id)
        assertFalse(notebook.save(IdeaDraft(again.title, ""), opened.id, again).idea.unfinished)
    }

    @Test
    fun anAcceptedProposalFinishesTheIdea() = runTest {
        val notebook = notebook()
        val id = notebook.save(IdeaDraft("Luz", "", unfinished = true), null).idea.id
        notebook.recordSubmission(id, "https://claude.ai/code/x")
        val url = "https://github.com/usuario/proyecto/pull/1"
        val idea = notebook.completeAccepted(listOf(Proposal(id, url, open = false, mergedAt = 20L))).ideas.single()
        assertEquals(url, idea.completion?.proposalUrl)
        assertFalse(idea.unfinished)
    }

    @Test
    fun listsOnlyTheUnfinishedIdeasWhenAsked() = runTest {
        val notebook = notebook()
        notebook.save(IdeaDraft("Lista", ""), null)
        val ideas = notebook.save(IdeaDraft("A medias", "", unfinished = true), null).contents.ideas
        assertEquals(listOf("A medias"), filterIdeas(ideas, "", false, unfinishedOnly = true).map { it.title })
        assertEquals(2, filterIdeas(ideas, "", false).size)
    }
}
