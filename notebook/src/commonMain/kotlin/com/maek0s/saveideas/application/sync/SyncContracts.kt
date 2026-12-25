package com.maek0s.saveideas.application.sync

import com.maek0s.saveideas.domain.NotebookContents
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable

/** The account in use; [id] tells accounts apart and [email] is what the user sees. */
data class SyncUser(val id: String, val email: String)

/** Thrown by [SyncAccount.signIn] when the browser did not bring a code. The message is shown as is. */
class SignInFailed(message: String) : Exception(message)

/** Thrown by a [SyncServer] when the user must sign in again. */
class SessionExpired : Exception()

/** Thrown when what arrived from the server needs a newer version of the app. */
class UpdateRequired : Exception()

/** The items that changed after the cursor sent, plus every item sent, as the server keeps them now. */
data class SyncBatch(val items: List<SyncItem>, val cursor: Long)

interface SyncServer {
    /**
     * Offers [changes] of [account], a [SyncUser.id], whose version is the one they start from. Throws
     * [SessionExpired], [UpdateRequired] or any other error when there is no connection. Must fail without sending
     * anything when another account is signed in, never change account halfway, and end on its own.
     */
    suspend fun exchange(account: String, changes: List<SyncItem>, after: Long): SyncBatch
}

interface SyncAccount {
    val user: StateFlow<SyncUser?>
    suspend fun signIn()

    /** Ends with [code] a sign-in that the system cut off. False, changing nothing, when none waits for a code. */
    suspend fun finishSignIn(code: String): Boolean
    suspend fun signOut()
}

/**
 * What this device knows of the server for [account]: each item as it last arrived and the changes that were sent
 * without hearing back, any of which the server may have stored.
 */
@Serializable
data class SyncState(
    val account: String,
    val cursor: Long = 0,
    val known: List<SyncItem> = emptyList(),
    val sent: List<SyncItem> = emptyList(),
)

interface SyncStore {
    /** Null when there is none or it is damaged. */
    suspend fun load(): SyncState?
    suspend fun save(state: SyncState)

    /** Keeps a copy of the notebook before it is first merged with an account. */
    suspend fun backUp(contents: NotebookContents)
}

/**
 * What was removed from the notebook and other devices may still have. Only this proves a deletion: an item can also
 * be missing because the notebook was lost or an older copy was restored.
 */
interface RemovalLog {
    suspend fun load(): Set<SyncKey>
    suspend fun save(removed: Set<SyncKey>)
}

sealed interface SyncStatus {
    data object SignedOut : SyncStatus
    data class Ready(val lastSyncedAt: Long?) : SyncStatus
    data object Working : SyncStatus

    /** The last attempt failed; it will be repeated. */
    data object Offline : SyncStatus
    data object Expired : SyncStatus
    data object UpdateRequired : SyncStatus

    /** Everything is synchronized but the idea called [title], and maybe others like it. */
    data class TooLong(val title: String) : SyncStatus
}
