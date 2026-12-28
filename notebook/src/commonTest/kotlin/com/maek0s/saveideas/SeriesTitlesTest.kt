package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.asDraft
import com.maek0s.saveideas.domain.numberedTitle
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest

class SeriesTitlesTest {
    private var now = 0L
    private val notebook = IdeaNotebook(MemoryRepository()) { ++now }

    private suspend fun save(title: String) = notebook.save(IdeaDraft(title, ""), null).idea
    private suspend fun retitle(idea: Idea, title: String) = notebook.save(idea.asDraft().copy(title = title), idea.id, idea).idea
    private fun titles() = notebook.contents.value!!.ideas.sortedBy(Idea::createdAt).map(Idea::title)

    @Test
    fun aRepeatedTitleNumbersBothIdeas() = runTest {
        save("Mejoras App")
        assertEquals("Mejoras App 2#", save(" mejoras  app ").title)
        assertEquals("Mejoras App 1#", titles().first())
    }

    @Test
    fun theSeriesGoesOnWithThePlainTitleOrWithATakenNumber() = runTest {
        repeat(3) { save("Mejoras") }
        save("Mejoras 2#")
        assertEquals(listOf("Mejoras 1#", "Mejoras 2#", "Mejoras 3#", "Mejoras 4#"), titles())
    }

    @Test
    fun theRestKeepTheirNumberWhenOneIsDeleted() = runTest {
        val second = List(3) { save("Mejoras") }[1]
        notebook.delete(second.id)
        save("Mejoras")
        assertEquals(listOf("Mejoras 1#", "Mejoras 3#", "Mejoras 4#"), titles())
    }

    @Test
    fun numberingAnIdeaIsNotAnEditAndReachesCompletedOnes() = runTest {
        val first = save("Mejoras")
        notebook.complete(first.id)
        save("Mejoras")
        val numbered = notebook.contents.value!!.ideas.first { it.id == first.id }
        assertEquals("Mejoras 1#", numbered.title)
        assertEquals(first.updatedAt, numbered.updatedAt)
        assertTrue(numbered.completion != null)
    }

    @Test
    fun changingATitleToATakenOneContinuesTheSeries() = runTest {
        save("Mejoras")
        val other = save("Otra")
        assertEquals("Mejoras 2#", retitle(other, "Mejoras").title)
        assertEquals(listOf("Mejoras 1#", "Mejoras 2#"), titles())
    }

    @Test
    fun ideasThatAlreadyHadTheSameTitleAreNumberedByAgeWhenOneIsSaved() = runTest {
        val first = save("Mejoras")
        val second = save("Otra")
        notebook.applySync { contents -> contents.copy(ideas = contents.ideas.map { it.copy(title = "Mejoras") }) }
        assertEquals("Mejoras 1#", notebook.save(first.asDraft().copy(details = "Texto"), first.id, first).idea.title)
        assertEquals("Mejoras 2#", notebook.contents.value!!.ideas.first { it.id == second.id }.title)
    }

    @Test
    fun aFreeTitleStaysAsWritten() = runTest {
        save("Mejoras")
        save("Mejoras 7#")
        save("#3")
        save("Mejoras App")
        assertEquals(listOf("Mejoras", "Mejoras 7#", "#3", "Mejoras App"), titles())
    }

    @Test
    fun anIdeaKeepsItsPlainTitleWhenOnlyItsTextChanges() = runTest {
        val plain = save("Mejoras")
        save("Mejoras 7#")
        assertEquals("Mejoras", notebook.save(plain.asDraft().copy(details = "Texto"), plain.id, plain).idea.title)
    }

    @Test
    fun theEditorKnowsTheTitleBeforeSaving() = runTest {
        val first = save("Mejoras")
        val ideas = listOf(first)
        assertEquals("Mejoras 2#", numberedTitle("mejoras", ideas, exceptId = null))
        assertNull(numberedTitle("Mejoras", ideas, exceptId = first.id))
        assertNull(numberedTitle(" ", ideas, exceptId = null))
    }

    @Test
    fun aSeriesNumberedTheOldWayIsRewrittenKeepingItsNumbers() = runTest {
        save("Mejoras")
        save("Otra")
        notebook.applySync { contents ->
            contents.copy(ideas = contents.ideas.map { it.copy(title = if (it.title == "Otra") "Mejoras #3" else "Mejoras #1") })
        }
        assertEquals("Mejoras 4#", save("Mejoras").title)
        assertEquals(listOf("Mejoras 1#", "Mejoras 3#", "Mejoras 4#"), titles())
    }

    @Test
    fun aTakenNumberWrittenTheOldWayGoesLast() = runTest {
        repeat(2) { save("Mejoras") }
        assertEquals("Mejoras 3#", save("Mejoras #2").title)
    }

    @Test
    fun theNumberFitsInTheLongestTitle() = runTest {
        save("a".repeat(140))
        assertEquals("a".repeat(137) + " 2#", save("a".repeat(140)).title)
    }
}
