package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.Proposal
import com.maek0s.saveideas.application.SILENT_AFTER
import com.maek0s.saveideas.application.STALLED_AFTER
import com.maek0s.saveideas.application.watchedAt
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaProgress
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.filterIdeas
import com.maek0s.saveideas.domain.needsUser
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

private const val SENT = 100L

class IdeaFollowingTest {
    private var now = 1_000L
    private val sent = Idea(
        id = "a", title = "Luz", details = "", favorite = false, createdAt = 10L, updatedAt = 20L,
        submission = IdeaSubmission("https://claude.ai/code/session_prueba", SENT),
    )

    private fun url(number: Int) = "https://github.com/usuario/proyecto/pull/$number"
    private fun open(number: Int = 1, updatedAt: Long? = now, attention: String? = null) =
        Proposal("a", url(number), open = true, mergedAt = null, updatedAt, attention)
    private fun accepted(vararg checks: ManualCheck, number: Int = 1, at: Long = 500L) =
        Proposal("a", url(number), open = false, mergedAt = at, updatedAt = at, checks = checks.toList())

    private suspend fun notebook(idea: Idea = sent): IdeaNotebook {
        val repository = MemoryRepository().apply { replace(NotebookContents(listOf(idea))) }
        return IdeaNotebook(repository) { now }.also { it.load() }
    }

    private suspend fun IdeaNotebook.follow(vararg proposals: Proposal) = followProposals(proposals.toList()).ideas.single()

    @Test
    fun saysWhatHappensWithAnOpenProposal() = runTest {
        val notebook = notebook()
        assertEquals(sent.copy(progress = IdeaProgress(DevelopmentStage.Checking, url(1))), notebook.follow(open()))

        val start = now
        now += STALLED_AFTER - 1
        assertEquals(DevelopmentStage.Checking, notebook.follow(open(updatedAt = start)).progress?.stage)
        now++
        assertEquals(DevelopmentStage.Stalled, notebook.follow(open(updatedAt = start)).progress?.stage)
        // The one that still moves counts, and it goes on by itself.
        assertEquals(IdeaProgress(DevelopmentStage.Checking, url(2)), notebook.follow(open(updatedAt = start), open(2)).progress)
        assertEquals(DevelopmentStage.Checking, notebook.follow(open(updatedAt = null)).progress?.stage)
    }

    @Test
    fun aRequestToTheUserGoesFirst() = runTest {
        val notebook = notebook()
        val blocked = notebook.follow(open(), open(2, attention = "Falta una clave"))
        assertEquals(IdeaProgress(DevelopmentStage.Blocked, url(2), "Falta una clave"), blocked.progress)
        assertTrue(blocked.needsUser)
        assertEquals(IdeaProgress(DevelopmentStage.Blocked, url(1)), notebook.follow(open(attention = "")).progress)
    }

    @Test
    fun noticesThatNothingArrived() = runTest {
        val notebook = notebook()
        now = SENT + SILENT_AFTER - 1
        assertNull(notebook.follow().progress)
        now++
        assertEquals(IdeaProgress(DevelopmentStage.Silent), notebook.follow().progress)
        assertEquals(DevelopmentStage.Checking, notebook.follow(open()).progress?.stage)
    }

    @Test
    fun doesNotComplainAboutWhatTheUserTookBack() = runTest {
        now = SENT + 10 * SILENT_AFTER
        assertNull(notebook(sent.copy(reopenedAt = SENT + 1)).follow().progress)
        assertNull(notebook(sent.copy(submission = null, unconfirmedSendAt = SENT)).follow().progress)
        assertNull(notebook(sent.copy(submission = null)).follow().progress)
    }

    @Test
    fun staysUntilTheUserHasTriedEverything() = runTest {
        val notebook = notebook()
        val proposal = accepted(ManualCheck("Abrir"), ManualCheck("Girar"), ManualCheck("Compilar", done = true))
        val testing = notebook.follow(proposal)
        assertEquals(
            IdeaProgress(DevelopmentStage.Testing, url(1), checks = proposal.checks), testing.progress,
        )
        assertNull(testing.completion)
        assertEquals(sent.updatedAt, testing.updatedAt)

        notebook.setManualCheck("a", "Abrir", true)
        // Asking again keeps what was tried, and so does an answer that leaves out the proposal.
        assertEquals(listOf(true, false, true), notebook.follow(proposal).progress?.checks?.map(ManualCheck::done))
        assertEquals(DevelopmentStage.Testing, notebook.follow().progress?.stage)

        notebook.setManualCheck("a", "Abrir", false)
        notebook.setManualCheck("a", "Girar", true)
        val tested = notebook.setManualCheck("a", "Abrir", true).ideas.single()
        assertEquals(sent.copy(completion = IdeaCompletion(now, url(1))), tested)
    }

    @Test
    fun aCorrectionKeepsWhatWasTried() = runTest {
        val notebook = notebook()
        val first = accepted(ManualCheck("Abrir"), ManualCheck("Girar"))
        notebook.follow(first)
        notebook.setManualCheck("a", "Abrir", true)
        assertEquals(DevelopmentStage.Checking, notebook.follow(first, open(2)).progress?.stage)

        val corrected = notebook.follow(first, accepted(ManualCheck("Girar"), ManualCheck("Guardar"), number = 2, at = 600L))
        val checks = listOf(ManualCheck("Abrir", true), ManualCheck("Girar"), ManualCheck("Guardar"))
        assertEquals(IdeaProgress(DevelopmentStage.Testing, url(2), checks = checks), corrected.progress)
    }

    @Test
    fun aNewSendOrCompletingStartsAgain() = runTest {
        val notebook = notebook()
        notebook.follow(accepted(ManualCheck("Abrir")))
        assertNull(notebook.recordSubmission("a", "https://claude.ai/code/otra").ideas.single().progress)

        val other = notebook()
        other.follow(accepted(ManualCheck("Abrir")))
        assertNull(other.complete("a").ideas.single().progress)
        assertNull(other.setManualCheck("a", "Abrir", true).ideas.single().progress)
    }

    @Test
    fun isWatchedOnlyWhileSomethingMayArrive() {
        val days = 24 * 3_600_000L
        assertTrue(sent.watchedAt(SENT + 2 * days))
        assertFalse(sent.watchedAt(SENT + 3 * days))
        assertFalse(sent.copy(progress = IdeaProgress(DevelopmentStage.Testing)).watchedAt(SENT))
        assertFalse(sent.copy(completion = IdeaCompletion(200L)).watchedAt(SENT))
        assertFalse(sent.copy(submission = null).watchedAt(SENT))
    }

    @Test
    fun theSentOnesThatWaitForTheUserGoFirst() {
        val waiting = sent.copy(id = "b", updatedAt = 1L, progress = IdeaProgress(DevelopmentStage.Silent))
        val ideas = listOf(waiting, sent, sent.copy(id = "c", submission = null))
        assertEquals(listOf("b", "a"), filterIdeas(ideas, "", false, sentOnly = true).map(Idea::id))
        assertEquals(listOf("a", "c", "b"), filterIdeas(ideas, "", false).map(Idea::id))
    }

    @Test
    fun theDevelopmentIsStoredOnlyWhenThereIsOne() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        fun stored() = disk.read(directory / "notebook.json") { readUtf8() }
        val repository = JsonIdeaRepository(directory, disk)
        repository.replace(NotebookContents(listOf(sent)))
        assertTrue(stored().startsWith("""{"schema":5,"""))
        assertFalse("progress" in stored())

        val testing = NotebookContents(
            listOf(sent.copy(progress = IdeaProgress(DevelopmentStage.Testing, url(1), checks = listOf(ManualCheck("Abrir", true))))),
        )
        repository.replace(testing)
        assertTrue(stored().startsWith("""{"schema":8,"""))
        assertEquals(testing, repository.load())
    }
}
