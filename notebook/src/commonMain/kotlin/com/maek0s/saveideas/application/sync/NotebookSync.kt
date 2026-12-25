package com.maek0s.saveideas.application.sync

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.SyncableNotebook
import com.maek0s.saveideas.domain.NotebookContents
import kotlin.concurrent.Volatile
import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException

private const val SAVE_DELAY = 3_000L
private const val VISIBLE_INTERVAL = 60_000L
private const val MAX_ROUNDS = 20

/** Between two attempts when the first one could not send everything. */
private const val CONTINUE_DELAY = 3_000L

/** Waits after consecutive failures; the last one repeats. */
private val RETRY_DELAYS = listOf(1, 2, 4, 8, 15).map { it * 60_000L }

/**
 * Keeps the notebook the same in every device of an account, one request at a time. [scope] must outlive the
 * screens. A failure never affects the notebook: its changes stay pending.
 */
class NotebookSync(
    private val notebook: IdeaNotebook,
    private val server: SyncServer,
    val account: SyncAccount,
    private val store: SyncStore,
    private val scope: CoroutineScope,
    private val timestamp: () -> Long,
) {
    /** The time between entering with an account and leaving it; what one started does not count in another. */
    private class Session(val user: SyncUser) {
        /** Attempts that must not wait; at most one is kept while another runs. */
        val requests = Channel<Unit>(Channel.CONFLATED)

        @Volatile
        var accepted = false
    }

    private val session = MutableStateFlow<Session?>(null)
    private var signingOut = false

    /** Held while the session changes or a result is used, so a result never outlives its session. */
    private val lock = Mutex()

    @Volatile
    private var visible = false

    private val currentStatus = MutableStateFlow(initialStatus(account.user.value))
    val status: StateFlow<SyncStatus> = currentStatus.asStateFlow()

    private val awaitingConfirmation = MutableStateFlow(false)

    /** True after entering with an account other than the last one; nothing is sent until it is accepted. */
    val confirmAccount: StateFlow<Boolean> = awaitingConfirmation.asStateFlow()

    private val failedSignIn = MutableStateFlow(false)

    /**
     * True when a sign-in finished after a restart failed, which nobody was waiting for. Whoever shows it calls
     * [forgetSignInFailure].
     */
    val signInFailed: StateFlow<Boolean> = failedSignIn.asStateFlow()

    fun forgetSignInFailure() {
        failedSignIn.value = false
    }

    /** Changes when a sign-in begins and when signing out: the failure of an earlier one no longer matters. */
    @Volatile
    private var latestSignIn = Any()

    private fun replaceSignIn() {
        latestSignIn = Any()
        failedSignIn.value = false
    }

    init {
        scope.launch { account.user.collect { followAccount() } }
        scope.launch { session.collectLatest { if (it != null) keepSynchronized(it) } }
    }

    suspend fun signIn() {
        replaceSignIn()
        account.signIn()
        beginAgain()
    }

    /** Ends with [code] a sign-in that the system cut off, if there is one. */
    suspend fun finishSignIn(code: String) {
        val signIn = latestSignIn
        val finished = try {
            account.finishSignIn(code)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (signIn === latestSignIn) failedSignIn.value = true
            throw error
        }
        if (finished) beginAgain()
    }

    /** Also with the same user, whose earlier session may have expired, and when the sign-in was cancelled too late. */
    private suspend fun beginAgain() = withContext(NonCancellable) {
        failedSignIn.value = false
        lock.withLock { begin(account.user.value, syncNow = true) }
    }

    // Not cancelled with its screen: the account could be left half closed.
    suspend fun signOut() = withContext(NonCancellable) {
        replaceSignIn()
        lock.withLock {
            signingOut = true
            begin(null)
        }
        try {
            account.signOut()
        } finally {
            lock.withLock { signingOut = false }
            followAccount()
        }
    }

    /** Lets the ideas of this device go up to the new account. */
    suspend fun acceptAccount() {
        val current = session.value ?: return
        ifCurrent(current) {
            current.accepted = true
            awaitingConfirmation.value = false
        }
        current.requests.trySend(Unit)
    }

    /**
     * True when an account has synchronized this device: what is removed from it with the session closed is also deleted
     * from the others after entering again with that account.
     */
    suspend fun hasSynchronized(): Boolean = try {
        store.load() != null
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        true // It exists but cannot be read now.
    }

    fun syncNow() {
        session.value?.requests?.trySend(Unit)
    }

    fun setVisible(visible: Boolean) {
        this.visible = visible
        if (visible) syncNow()
    }

    /** Starts or ends the session if the account changed on its own, for example when the app opens. */
    private suspend fun followAccount() = lock.withLock {
        val user = account.user.value
        if (!signingOut && user?.id != session.value?.user?.id) begin(user)
    }

    /** With [lock] held. */
    private fun begin(user: SyncUser?, syncNow: Boolean = false) {
        val next = user?.let(::Session)
        session.value = next
        awaitingConfirmation.value = false
        currentStatus.value = initialStatus(user)
        if (syncNow || visible) next?.requests?.trySend(Unit)
    }

    /** False, without running [use], when [session] is over. */
    private suspend fun ifCurrent(session: Session, use: suspend () -> Unit): Boolean = lock.withLock {
        val current = this.session.value === session && account.user.value?.id == session.user.id
        if (current) use()
        current
    }

    // When

    private suspend fun keepSynchronized(session: Session) = coroutineScope {
        val saves = Channel<Unit>(Channel.CONFLATED)
        launch {
            notebook.contents.filterNotNull().collectLatest {
                delay(SAVE_DELAY)
                saves.send(Unit)
            }
        }
        var failures = 0
        var result: SyncStatus? = null
        while (true) {
            if (result != SyncStatus.Offline) failures = 0
            when (result) {
                SyncStatus.Expired -> awaitCancellation()
                SyncStatus.UpdateRequired -> session.requests.receive()
                SyncStatus.Working -> withTimeoutOrNull(CONTINUE_DELAY) { session.requests.receive() }
                SyncStatus.Offline -> {
                    val wait = RETRY_DELAYS[failures.coerceAtMost(RETRY_DELAYS.lastIndex)]
                    failures++
                    withTimeoutOrNull(wait) { session.requests.receive() }
                }
                else -> awaitTrigger(session, saves)
            }
            result = attempt(session)
        }
    }

    private suspend fun awaitTrigger(session: Session, saves: ReceiveChannel<Unit>) {
        while (true) {
            if (!visible) return awaitRequestOrSave(session, saves)
            withTimeoutOrNull(VISIBLE_INTERVAL) { awaitRequestOrSave(session, saves) }?.let { return }
            // It may have been hidden meanwhile; showing it again is a request.
            if (visible) return
        }
    }

    private suspend fun awaitRequestOrSave(session: Session, saves: ReceiveChannel<Unit>) {
        while (true) {
            val due = select {
                session.requests.onReceive { true }
                saves.onReceive { hasPendingChanges(session) }
            }
            if (due) return
        }
    }

    /** What a synchronization brought is not pending, nor what an earlier attempt already sent. */
    private suspend fun hasPendingChanges(session: Session): Boolean = try {
        val stored = notebook.readForSync()
        val state = store.load()
        state?.account != session.user.id || !state.belongsTo(stored) || state.pendingIn(stored).isNotEmpty()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        true // The attempt will find the same problem and be repeated later.
    }

    // What

    /** Synchronizes and shows the result; null when nothing was done and Working when there is more to send. */
    private suspend fun attempt(session: Session): SyncStatus? {
        val result = try {
            synchronize(session)
        } catch (_: SessionExpired) {
            SyncStatus.Expired
        } catch (_: UpdateRequired) {
            SyncStatus.UpdateRequired
        } catch (_: Exception) {
            // The server's own time limit is also a cancellation, but not of this coroutine.
            currentCoroutineContext().ensureActive()
            SyncStatus.Offline
        }
        if (result != null) ifCurrent(session) { currentStatus.value = result }
        return result
    }

    private suspend fun synchronize(session: Session): SyncStatus? {
        var restarted = false
        var asked = false
        var pendingAtFirst = 0
        var round = 0
        while (true) {
            val stored = notebook.readForSync()
            var state = stateFor(session, stored) ?: return null
            // Once is enough: if the log cannot be written, something could always be missing.
            if (!restarted && !state.belongsTo(stored)) {
                restarted = true
                asked = false
                state = SyncState(session.user.id).also { store.save(it) }
            }
            val outgoing = state.outgoingIn(stored)
            if (asked && outgoing.request.isEmpty()) {
                return outgoing.tooLongTitle?.let(SyncStatus::TooLong) ?: SyncStatus.Ready(timestamp())
            }
            val pending = state.pendingIn(stored).size
            if (round == 0) pendingAtFirst = pending
            // Without progress, something is wrong and the next attempt must wait like after a failure.
            if (round == MAX_ROUNDS) return if (pending < pendingAtFirst) SyncStatus.Working else SyncStatus.Offline
            if (!exchange(session, state, outgoing.request)) return null
            asked = true
            round++
        }
    }

    /** Null while the user has not accepted that the ideas go up to a different account. */
    private suspend fun stateFor(session: Session, notebook: SyncableNotebook): SyncState? {
        val state = store.load()
        if (state?.account == session.user.id) return state
        if (state != null && !session.accepted) {
            ifCurrent(session) { awaitingConfirmation.value = true }
            return null
        }
        // An empty notebook has nothing to keep, and could replace the copy of the one that was lost.
        if (notebook.contents != NotebookContents()) store.backUp(notebook.contents)
        return SyncState(session.user.id).also { store.save(it) }
    }

    /** False when the session ended before the answer could be used. */
    private suspend fun exchange(session: Session, state: SyncState, request: List<SyncItem>): Boolean {
        // Before sending: if the answer is lost, the change must be recognized when it comes back.
        val sending = state.sending(request)
        if (sending != state) store.save(sending)
        if (!ifCurrent(session) { currentStatus.value = SyncStatus.Working }) return false
        val batch = server.exchange(session.user.id, request, state.cursor)
        return ifCurrent(session) {
            val before = sending.withoutLost(request, batch)
            val after = before.received(batch)
            notebook.applySync(before.arrivingIn(batch)) { current -> mergeReceived(current, before, batch) }
            // After the notebook: repeating a merge changes nothing, but a skipped one would lose changes.
            // The stored one is [sending], also when it did not have to be saved.
            if (after != sending) store.save(after)
            notebook.forgetRemovalsExcept(after.liveKeys())
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    private fun mergeReceived(current: NotebookContents, state: SyncState, batch: SyncBatch): NotebookContents = try {
        merge(current, state.baseFor(current, batch), batch.items, timestamp()) { Uuid.random().toString() }
    } catch (_: SerializationException) {
        throw UpdateRequired()
    } catch (_: IllegalStateException) {
        throw UpdateRequired()
    }
}

private fun initialStatus(user: SyncUser?): SyncStatus = if (user == null) SyncStatus.SignedOut else SyncStatus.Ready(null)
