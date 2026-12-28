package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.ManualCheck
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val CHECK_INTERVAL = 60_000L

/** A change proposal that carries the mark of an idea. */
data class Proposal(
    val ideaId: String,
    val url: String,
    val open: Boolean,
    val mergedAt: Long?,
    /** When it last moved; null when that is not known. */
    val updatedAt: Long? = null,
    /** What is asked of the user, which may be empty; null when nothing is. */
    val attention: String? = null,
    /** What the user should try once it is accepted. */
    val checks: List<ManualCheck> = emptyList(),
    /** What is answered to the user; null when there is nothing. */
    val answer: String? = null,
)

/** Boundary for reading the change proposals of the user's projects. */
fun interface ProposalSource {
    /**
     * Null when there is no key. Throws [ProposalKeyRejected] or any other error; never a partial result.
     * [since] is only a hint of how far back proposals can be: older ones may be left out. Must end on its own,
     * because no other check starts meanwhile.
     */
    suspend fun proposals(since: Long): List<Proposal>?
}

/** Thrown by a [ProposalSource] when its key is not valid. */
class ProposalKeyRejected : Exception()

/** The stored key that a [ProposalSource] uses. */
interface ProposalSettings {
    val saved: StateFlow<Boolean>

    /** Throws [InvalidConnection]. */
    suspend fun save(key: String)

    suspend fun clear()
}

/** Follows the sent ideas through their proposals; [scope] must outlive the screen that asks for it. */
class ProposalCheck(
    private val notebook: IdeaNotebook,
    private val source: ProposalSource,
    private val settings: ProposalSettings,
    private val scope: CoroutineScope,
    private val timestamp: () -> Long,
) {
    /** Identifies the question whose result counts; replacing it discards the one that is running. */
    private val current = MutableStateFlow<Any?>(null)

    /** Held while the key changes or a result is used, so a result never outlives the key it came from. */
    private val lock = Mutex()
    private val rejected = MutableStateFlow(false)

    @Volatile
    private var lastAskedAt: Long? = null

    val keySaved: StateFlow<Boolean> = settings.saved
    val keyRejected: StateFlow<Boolean> = rejected.asStateFlow()

    /**
     * Asks in the background, unless it is already asking or did so less than a minute ago, which does not matter when
     * the user [insists]. Returns what to wait for, or null when it was already asking.
     */
    fun check(insists: Boolean = false): Job? {
        val question = Any()
        return if (current.compareAndSet(null, question)) start(question, ignoreInterval = insists) else null
    }

    /** Asks now and, until it is cancelled, again and again while Claude may still be working on an idea. */
    suspend fun keepChecking(): Nothing {
        check()
        while (true) {
            // A little more than the interval, which starts to count after the question is asked.
            delay(CHECK_INTERVAL + 1_000)
            if (notebook.contents.value?.ideas.orEmpty().any { it.watchedAt(timestamp()) }) check()
        }
    }

    /** Throws [InvalidConnection]; once the key is saved, asks with it without waiting for the interval. */
    suspend fun saveKey(key: String) {
        val question = Any()
        // Not cancelled with its screen: the key could be stored while the result of the earlier one still counted.
        withContext(NonCancellable) {
            replaceKey(question) { settings.save(key) }
            start(question, ignoreInterval = true)
        }
    }

    suspend fun clearKey() = withContext(NonCancellable) { replaceKey(null) { settings.clear() } }

    /** Discards the running question, whose key is no longer the saved one, in favour of [next]. */
    private suspend fun replaceKey(next: Any?, change: suspend () -> Unit) = lock.withLock {
        change()
        current.value = next
        rejected.value = false
    }

    private fun start(question: Any, ignoreInterval: Boolean): Job = scope.launch {
        try {
            ask(question, ignoreInterval)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            // Offline, a limit or a notebook that cannot be saved: the ideas stay pending for the next check.
        } finally {
            current.compareAndSet(question, null)
        }
    }

    private suspend fun ask(question: Any, ignoreInterval: Boolean) {
        val contents = notebook.contents.filterNotNull().first()
        if (current.value !== question) return
        val now = timestamp()
        val previouslyAskedAt = lastAskedAt
        // A clock that was set back must not stop the checks until it catches up.
        val recent = previouslyAskedAt != null && now - previouslyAskedAt in 0 until CHECK_INTERVAL
        if (recent && !ignoreInterval) return
        // Not the last send: a proposal from an earlier one may still be open, and it holds the idea back.
        val since = contents.ideas.filter { it.awaitingProposalSince() != null }.minOfOrNull(Idea::createdAt) ?: return
        lastAskedAt = now
        val proposals = try {
            source.proposals(since)
        } catch (_: ProposalKeyRejected) {
            ifCurrent(question) { rejected.value = true }
            return
        }
        ifCurrent(question) {
            if (proposals == null) {
                lastAskedAt = previouslyAskedAt
            } else {
                rejected.value = false
                notebook.followProposals(proposals)
            }
        }
    }

    private suspend fun ifCurrent(question: Any, use: suspend () -> Unit) = lock.withLock {
        if (current.value === question) use()
    }
}
