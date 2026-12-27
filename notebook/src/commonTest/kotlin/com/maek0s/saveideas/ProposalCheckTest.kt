package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.Proposal
import com.maek0s.saveideas.application.ProposalCheck
import com.maek0s.saveideas.application.ProposalKeyRejected
import com.maek0s.saveideas.application.ProposalSettings
import com.maek0s.saveideas.application.ProposalSource
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProgress
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.domain.NotebookContents
import kotlin.coroutines.cancellation.CancellationException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val NOW = 1_000L
private const val INTERVAL = 60_000L

@OptIn(ExperimentalCoroutinesApi::class)
class ProposalCheckTest {
    private class RecordingRepository(private val memory: IdeaRepository = MemoryRepository()) : IdeaRepository by memory {
        var failing = false
        var writes = 0
        override suspend fun replace(contents: NotebookContents) {
            check(!failing) { "disco lleno" }
            writes++
            memory.replace(contents)
        }
    }

    private class FakeSource(var answer: suspend () -> List<Proposal>? = { emptyList() }) : ProposalSource {
        val asked = mutableListOf<Long>()
        override suspend fun proposals(since: Long): List<Proposal>? {
            asked += since
            return answer()
        }
    }

    private class FakeSettings : ProposalSettings {
        override val saved = MutableStateFlow(true)
        var saving: suspend () -> Unit = {}
        override suspend fun save(key: String) {
            if (key.isBlank()) throw InvalidConnection("Pega el token.")
            saving()
            saved.value = true
        }
        override suspend fun clear() { saved.value = false }
    }

    private fun idea(id: String, sentAt: Long? = 100L) = Idea(
        id = id, title = id, details = "", favorite = false, createdAt = 10L, updatedAt = 20L,
        submission = sentAt?.let { IdeaSubmission("https://claude.ai/code/session_prueba", it) },
    )

    private fun url(number: Int) = "https://github.com/usuario/proyecto/pull/$number"
    private fun accepted(id: String, at: Long, number: Int = 1) = Proposal(id, url(number), open = false, mergedAt = at)
    private fun open(id: String, number: Int = 2) = Proposal(id, url(number), open = true, mergedAt = null)

    private suspend fun notebook(
        vararg ideas: Idea,
        repository: IdeaRepository = MemoryRepository(),
        clock: () -> Long = { NOW },
    ): IdeaNotebook {
        repository.replace(NotebookContents(ideas.toList()))
        return IdeaNotebook(repository, timestamp = clock).also { it.load() }
    }

    private fun TestScope.proposalCheck(
        notebook: IdeaNotebook,
        source: ProposalSource,
        settings: ProposalSettings = FakeSettings(),
        scope: CoroutineScope = backgroundScope,
    ) = ProposalCheck(notebook, source, settings, scope) { currentTime }

    private fun TestScope.checkNow(check: ProposalCheck) {
        check.check()
        runCurrent()
    }

    // The rule

    @Test
    fun completesAnIdeaWhenItsProposalWasAccepted() = runTest {
        val sent = idea("a").copy(remindAt = 5_000L)
        val others = listOf(idea("b"), idea("A"))
        val notebook = notebook(sent, *others.toTypedArray())

        val proposals = listOf(accepted("a", 200L, 1), accepted("a", 300L, 2), accepted("a", 250L, 3), accepted("missing", 200L))
        val contents = notebook.followProposals(proposals)

        val completed = sent.copy(completion = IdeaCompletion(NOW, url(2)), remindAt = null)
        assertEquals(listOf(completed) + others, contents.ideas)
        assertEquals(contents, notebook.contents.value)
        assertEquals(contents, notebook.load())
    }

    @Test
    fun waitsWhileAnotherProposalIsOpen() = runTest {
        val notebook = notebook(idea("a"))
        val checking = listOf(idea("a").copy(progress = IdeaProgress(DevelopmentStage.Checking, url(2))))

        assertEquals(checking, notebook.followProposals(listOf(accepted("a", 200L), open("a"))).ideas)
        assertEquals(checking, notebook.followProposals(listOf(open("a"))).ideas)
    }

    @Test
    fun ignoresProposalsThatWereClosed() = runTest {
        val repository = RecordingRepository()
        val notebook = notebook(idea("a"), repository = repository)
        val before = notebook.contents.value
        val writes = repository.writes
        val closed = Proposal("a", url(1), open = false, mergedAt = null)

        assertEquals(before, notebook.followProposals(listOf(closed)))
        assertEquals(before, notebook.followProposals(emptyList()))
        assertEquals(writes, repository.writes)

        // A closed proposal does not hold back an accepted one either.
        assertEquals(url(3), notebook.followProposals(listOf(closed, accepted("a", 200L, 3))).ideas.single().completion?.proposalUrl)
    }

    @Test
    fun doesNotCompleteAReopenedIdeaAgain() = runTest {
        var clock = 300L
        val notebook = notebook(idea("a")) { clock }
        notebook.followProposals(listOf(accepted("a", 200L)))
        clock = 400L
        val reopened = notebook.reopen("a")

        assertEquals(reopened, notebook.followProposals(listOf(accepted("a", 200L))))
        assertEquals(reopened, notebook.followProposals(listOf(accepted("a", 400L))))

        clock = 600L
        val completed = notebook.followProposals(listOf(accepted("a", 200L), accepted("a", 401L, 2)))
        assertEquals(IdeaCompletion(600L, url(2)), completed.ideas.single().completion)
    }

    @Test
    fun doesNotCompleteAReopenedIdeaAgainWhenThePhoneClockIsBehind() = runTest {
        val mergedAt = 1_000_000L
        var clock = mergedAt - 120_000L
        val notebook = notebook(idea("a")) { clock }

        val completed = notebook.followProposals(listOf(accepted("a", mergedAt)))
        assertEquals(IdeaCompletion(mergedAt, url(1)), completed.ideas.single().completion)
        clock += 1_000L
        val reopened = notebook.reopen("a")
        assertNull(reopened.ideas.single().completion)

        assertEquals(reopened, notebook.followProposals(listOf(accepted("a", mergedAt))))

        val later = listOf(accepted("a", mergedAt), accepted("a", mergedAt + 1, 2))
        assertEquals(IdeaCompletion(mergedAt + 1, url(2)), notebook.followProposals(later).ideas.single().completion)
    }

    @Test
    fun doesNotUseAProposalFromAnEarlierSend() = runTest {
        val notebook = notebook(idea("a"), idea("b").copy(unconfirmedSendAt = 300L))
        val before = notebook.load()

        val earlier = listOf(accepted("a", 99L), accepted("a", 100L), accepted("b", 200L), accepted("b", 300L))
        assertEquals(before, notebook.followProposals(earlier))
    }

    @Test
    fun completesAnUnconfirmedSendWithAnAcceptedProposal() = runTest {
        val notebook = notebook(idea("a", sentAt = null).copy(unconfirmedSendAt = 100L))

        val completed = notebook.followProposals(listOf(accepted("a", 101L)))

        assertEquals(IdeaCompletion(NOW, url(1)), completed.ideas.single().completion)
    }

    @Test
    fun neverCompletesAnIdeaThatWasNotSent() = runTest {
        val notebook = notebook(idea("a", sentAt = null), idea("b", sentAt = null).copy(reopenedAt = 50L))
        val before = notebook.load()

        assertEquals(before, notebook.followProposals(listOf(accepted("a", 200L), accepted("b", 200L))))
    }

    // When to ask

    @Test
    fun asksFromTheCreationOfTheOldestPendingIdea() = runTest {
        val source = FakeSource()
        val notebook = notebook(
            idea("not sent", sentAt = null),
            idea("completed").copy(completion = IdeaCompletion(200L)),
            idea("sent").copy(createdAt = 50L),
            idea("resent").copy(createdAt = 40L, unconfirmedSendAt = 400L),
            idea("reopened").copy(createdAt = 30L, reopenedAt = 500L),
        )

        checkNow(proposalCheck(notebook, source))

        assertEquals(listOf(30L), source.asked)
    }

    @Test
    fun seesAnOlderOpenProposalOfAResentIdea() = runTest {
        val resent = idea("resent", sentAt = 400L)
        val reopened = idea("reopened").copy(reopenedAt = 400L)
        val notebook = notebook(resent, reopened)
        // Like a source that leaves out what has not changed since the given moment.
        val changes = listOf(150L to open("resent"), 150L to open("reopened"), 500L to accepted("resent", 500L), 500L to accepted("reopened", 500L))
        var answered = 0
        val check = proposalCheck(notebook, { since ->
            answered++
            changes.filter { it.first >= since }.map { it.second }
        })

        checkNow(check)

        assertEquals(1, answered)
        val checking = IdeaProgress(DevelopmentStage.Checking, url(2))
        assertEquals(listOf(resent, reopened).map { it.copy(progress = checking) }, notebook.load().ideas)
    }

    @Test
    fun doesNotAskWithoutPendingIdeas() = runTest {
        val source = FakeSource()
        val notebook = notebook(idea("a", sentAt = null), idea("b").copy(completion = IdeaCompletion(200L)))
        val check = proposalCheck(notebook, source)

        checkNow(check)
        assertTrue(source.asked.isEmpty())

        // That check did not use up the interval.
        notebook.reopen("b")
        checkNow(check)
        assertEquals(1, source.asked.size)
    }

    @Test
    fun waitsUntilTheNotebookIsOpen() = runTest {
        val repository = MemoryRepository().apply { replace(NotebookContents(listOf(idea("a")))) }
        val notebook = IdeaNotebook(repository) { NOW }
        val source = FakeSource { listOf(accepted("a", 200L)) }
        val check = proposalCheck(notebook, source)

        repeat(2) { checkNow(check) }
        assertTrue(source.asked.isEmpty())

        notebook.load()
        runCurrent()
        assertEquals(1, source.asked.size)
        assertEquals(url(1), notebook.load().ideas.single().completion?.proposalUrl)
    }

    @Test
    fun checksAtMostOnceAMinuteUnlessTheUserInsists() = runTest {
        val source = FakeSource()
        val check = proposalCheck(notebook(idea("a")), source)

        repeat(2) { check.check() }
        runCurrent()
        assertEquals(1, source.asked.size)

        advanceTimeBy(INTERVAL - 1)
        checkNow(check)
        assertEquals(1, source.asked.size)

        advanceTimeBy(1)
        // A failed question counts too.
        source.answer = { error("sin conexión") }
        checkNow(check)
        assertEquals(2, source.asked.size)
        checkNow(check)
        assertEquals(2, source.asked.size)

        check.check(insists = true)
        runCurrent()
        assertEquals(3, source.asked.size)
    }

    @Test
    fun keepsCheckingUntilClaudeFinishes() = runTest {
        val source = FakeSource()
        val notebook = notebook(idea("a"))
        val checking = backgroundScope.launch { proposalCheck(notebook, source).keepChecking() }
        runCurrent()
        assertEquals(1, source.asked.size)

        val testing = listOf(accepted("a", 200L).copy(checks = listOf(ManualCheck("Abrir"))))
        source.answer = { testing }
        advanceTimeBy(INTERVAL + 2_000)
        assertEquals(DevelopmentStage.Testing, notebook.contents.value?.ideas?.single()?.progress?.stage)

        advanceTimeBy(10 * INTERVAL)
        assertEquals(2, source.asked.size)
        checking.cancel()
    }

    @Test
    fun countsTheIntervalFromTheStartAndAsksOneAtATime() = runTest {
        val answer = CompletableDeferred<List<Proposal>>()
        val source = FakeSource { answer.await() }
        val check = proposalCheck(notebook(idea("a")), source)

        checkNow(check)
        advanceTimeBy(INTERVAL)
        checkNow(check)
        assertEquals(1, source.asked.size)

        answer.complete(emptyList())
        runCurrent()
        checkNow(check)
        assertEquals(2, source.asked.size)
    }

    @Test
    fun doesNotUseUpTheIntervalWithoutAKey() = runTest {
        val source = FakeSource { null }
        val notebook = notebook(idea("a"))
        val check = proposalCheck(notebook, source)

        checkNow(check)
        source.answer = { listOf(accepted("a", 200L)) }
        checkNow(check)

        assertEquals(2, source.asked.size)
        assertEquals(url(1), notebook.load().ideas.single().completion?.proposalUrl)
    }

    // The key

    @Test
    fun checksAgainAfterSavingAKey() = runTest {
        val source = FakeSource { throw ProposalKeyRejected() }
        val settings = FakeSettings()
        val check = proposalCheck(notebook(idea("a")), source, settings)
        checkNow(check)
        assertTrue(check.keyRejected.value)

        assertFailsWith<InvalidConnection> { check.saveKey(" ") }
        runCurrent()
        assertTrue(check.keyRejected.value)
        assertEquals(1, source.asked.size)

        val answer = CompletableDeferred<List<Proposal>>()
        source.answer = { answer.await() }
        check.saveKey("github_pat_prueba")
        assertFalse(check.keyRejected.value)
        runCurrent()
        assertEquals(2, source.asked.size)
        assertTrue(check.keySaved.value)
    }

    @Test
    fun reportsARejectedKeyAndKeepsTheIdeas() = runTest {
        val source = FakeSource { throw ProposalKeyRejected() }
        val notebook = notebook(idea("a"))
        val before = notebook.contents.value
        val check = proposalCheck(notebook, source)

        checkNow(check)
        assertTrue(check.keyRejected.value)
        assertEquals(before, notebook.load())

        advanceTimeBy(INTERVAL)
        source.answer = { emptyList() }
        checkNow(check)
        assertFalse(check.keyRejected.value)

        advanceTimeBy(INTERVAL)
        source.answer = { throw ProposalKeyRejected() }
        checkNow(check)
        assertTrue(check.keyRejected.value)
        check.clearKey()
        assertFalse(check.keyRejected.value)
        assertFalse(check.keySaved.value)
    }

    @Test
    fun ignoresTheResultOfAKeyThatWasReplaced() = runTest {
        val source = FakeSource()
        val notebook = notebook(idea("a"))
        val before = notebook.contents.value
        val check = proposalCheck(notebook, source)
        val answers = List(4) { CompletableDeferred<List<Proposal>>() }

        source.answer = { answers[0].await() }
        checkNow(check)
        source.answer = { answers[1].await() }
        check.saveKey("github_pat_prueba")
        runCurrent()
        assertEquals(2, source.asked.size)

        answers[0].completeExceptionally(ProposalKeyRejected())
        runCurrent()
        assertFalse(check.keyRejected.value)
        // The end of the older question does not hide that the newer one is still running.
        advanceTimeBy(INTERVAL)
        checkNow(check)
        assertEquals(2, source.asked.size)

        source.answer = { answers[2].await() }
        check.saveKey("github_pat_otra")
        runCurrent()
        answers[1].complete(listOf(accepted("a", 200L)))
        runCurrent()
        assertEquals(before, notebook.load())

        check.clearKey()
        answers[2].completeExceptionally(ProposalKeyRejected())
        runCurrent()
        assertFalse(check.keyRejected.value)

        source.answer = { answers[3].await() }
        check.saveKey("github_pat_prueba")
        runCurrent()
        answers[3].complete(listOf(accepted("a", 200L)))
        runCurrent()
        assertEquals(url(1), notebook.load().ideas.single().completion?.proposalUrl)
    }

    @Test
    fun keepsCheckingAfterAKeyIsRefused() = runTest {
        val source = FakeSource { listOf(accepted("a", 200L)) }
        val notebook = notebook(idea("a"))
        val check = proposalCheck(notebook, source)

        assertFailsWith<InvalidConnection> { check.saveKey(" ") }
        checkNow(check)

        assertEquals(1, source.asked.size)
        assertEquals(url(1), notebook.load().ideas.single().completion?.proposalUrl)
    }

    @Test
    fun discardsAResultThatArrivesWhileTheKeyIsBeingSaved() = runTest {
        val answer = CompletableDeferred<List<Proposal>>()
        val source = FakeSource { answer.await() }
        val settings = FakeSettings()
        val notebook = notebook(idea("a"))
        val before = notebook.contents.value
        val check = proposalCheck(notebook, source, settings)
        checkNow(check)
        val written = CompletableDeferred<Unit>()
        settings.saving = { written.await() }
        source.answer = { emptyList() }

        val saving = launch { check.saveKey("github_pat_prueba") }
        runCurrent()
        answer.complete(listOf(accepted("a", 200L)))
        runCurrent()
        written.complete(Unit)
        runCurrent()

        assertTrue(saving.isCompleted)
        assertEquals(2, source.asked.size)
        assertEquals(before, notebook.load())
    }

    @Test
    fun finishesReplacingTheKeyAfterTheScreenIsClosed() = runTest {
        val source = FakeSource { throw ProposalKeyRejected() }
        val settings = FakeSettings()
        val check = proposalCheck(notebook(idea("a")), source, settings)
        checkNow(check)
        val written = CompletableDeferred<Unit>()
        settings.saving = { written.await() }
        source.answer = { emptyList() }

        val screen = launch { check.saveKey("github_pat_prueba") }
        runCurrent()
        screen.cancel()
        written.complete(Unit)
        runCurrent()

        assertFalse(check.keyRejected.value)
        assertEquals(2, source.asked.size)
    }

    // Failures and changes made meanwhile

    @Test
    fun staysQuietOnOtherErrors() = runTest {
        val source = FakeSource { error("respuesta rara") }
        val notebook = notebook(idea("a"))
        val before = notebook.contents.value
        val scope = backgroundScope + Job()
        val check = proposalCheck(notebook, source, scope = scope)

        check.check()
        val failed = scope.coroutineContext.job.children.single()
        runCurrent()
        assertTrue(failed.isCompleted)
        assertFalse(failed.isCancelled)

        advanceTimeBy(INTERVAL)
        source.answer = { throw CancellationException("cancelada") }
        check.check()
        val cancelled = scope.coroutineContext.job.children.single()
        runCurrent()
        assertTrue(cancelled.isCancelled)

        assertFalse(check.keyRejected.value)
        assertEquals(before, notebook.load())
        advanceTimeBy(INTERVAL)
        checkNow(check)
        assertEquals(3, source.asked.size)
    }

    @Test
    fun keepsChangesMadeWhileAsking() = runTest {
        val ids = listOf("edited", "deleted", "completed", "reopened")
        val answer = CompletableDeferred<List<Proposal>>()
        val notebook = notebook(*ids.map { idea(it) }.toTypedArray())
        val check = proposalCheck(notebook, FakeSource { answer.await() })

        checkNow(check)
        notebook.save(IdeaDraft("Luz de otoño", "Detalle"), "edited")
        notebook.delete("deleted")
        notebook.complete("completed")
        notebook.complete("reopened")
        notebook.reopen("reopened")
        answer.complete(ids.map { accepted(it, 200L) })
        runCurrent()

        val stored = notebook.load().ideas.associateBy(Idea::id)
        assertEquals(setOf("edited", "completed", "reopened"), stored.keys)
        assertEquals("Luz de otoño", stored.getValue("edited").title)
        assertEquals(IdeaCompletion(NOW, url(1)), stored.getValue("edited").completion)
        assertEquals(IdeaCompletion(NOW), stored.getValue("completed").completion)
        assertNull(stored.getValue("reopened").completion)
    }

    @Test
    fun triesAgainWhenTheNotebookCannotBeSaved() = runTest {
        val repository = RecordingRepository()
        val notebook = notebook(idea("a"), repository = repository)
        val before = notebook.contents.value
        val check = proposalCheck(notebook, FakeSource { listOf(accepted("a", 200L)) })

        repository.failing = true
        checkNow(check)
        assertEquals(before, notebook.contents.value)
        assertFalse(check.keyRejected.value)

        repository.failing = false
        advanceTimeBy(INTERVAL)
        checkNow(check)
        assertEquals(IdeaCompletion(NOW, url(1)), notebook.contents.value?.ideas?.single()?.completion)
    }
}
