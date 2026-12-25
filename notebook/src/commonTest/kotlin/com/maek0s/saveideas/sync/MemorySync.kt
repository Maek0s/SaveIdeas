package com.maek0s.saveideas.sync

import com.maek0s.saveideas.application.sync.RemovalLog
import com.maek0s.saveideas.application.sync.SyncAccount
import com.maek0s.saveideas.application.sync.SyncBatch
import com.maek0s.saveideas.application.sync.SyncItem
import com.maek0s.saveideas.application.sync.SyncKey
import com.maek0s.saveideas.application.sync.SyncServer
import com.maek0s.saveideas.application.sync.SyncState
import com.maek0s.saveideas.application.sync.SyncStore
import com.maek0s.saveideas.application.sync.SyncUser
import com.maek0s.saveideas.domain.NotebookContents
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** Follows the rules of sync_items in supabase/migrations/202612250001_sync.sql. */
internal class MemorySyncServer {
    private class Stored(var latest: Long = 0, var items: Map<SyncKey, SyncItem> = emptyMap())

    private val accounts = mutableMapOf<String, Stored>()

    fun items(account: String = "ana"): List<SyncItem> = accounts[account]?.items?.values?.toList().orEmpty()
    fun live(account: String = "ana"): List<SyncItem> = items(account).filter { it.data != null }

    /** Loses one item, as a restored database could. */
    fun forget(key: SyncKey, account: String = "ana") { accounts.getValue(account).run { items = items - key } }

    fun exchange(account: String, changes: List<SyncItem>, after: Long): SyncBatch {
        val stored = accounts.getOrPut(account) { Stored() }
        require(after >= 0) { "invalid" }
        require(after <= stored.latest) { "cursor ahead" }
        require(changes.size <= 100 && changes.distinctBy(SyncItem::key).size == changes.size) { "invalid" }
        // Checked before anything is stored: an invalid request saves nothing.
        changes.forEach { change ->
            require(change.key.id.length in 1..64 && change.version >= 0) { "invalid" }
            val text = change.data?.jsonbText().orEmpty()
            require(text.encodeToByteArray().size <= 262_144 && "\\u0000" !in text) { "invalid" }
        }
        changes.forEach { change ->
            if (change.version != (stored.items[change.key]?.version ?: 0L)) return@forEach
            stored.items += change.key to change.copy(version = ++stored.latest)
        }
        val sent = changes.map(SyncItem::key)
        val answer = stored.items.values.filter { it.version > after || it.key in sent }.sortedBy(SyncItem::version)
        return SyncBatch(answer, stored.latest)
    }

    /** jsonb::text writes a space after each colon and comma. */
    private fun JsonElement.jsonbText(): String = when (this) {
        is JsonObject -> entries.joinToString(", ", "{", "}") { (name, value) -> "${JsonPrimitive(name)}: ${value.jsonbText()}" }
        is JsonArray -> joinToString(", ", "[", "]") { it.jsonbText() }
        is JsonPrimitive -> toString()
    }
}

internal class Request(val at: Long, val account: String?, val changes: List<SyncItem>, val after: Long)

/** The connection of one device; [before] and [after] run around the work of the server. */
internal class MemoryConnection(
    private val server: MemorySyncServer,
    private val account: SyncAccount,
    private val now: () -> Long,
) : SyncServer {
    val requests = mutableListOf<Request>()
    var before: suspend () -> Unit = {}
    var after: suspend () -> Unit = {}
    var transform: (SyncBatch) -> SyncBatch = { it }
    var running = 0
        private set
    var mostRunning = 0
        private set

    override suspend fun exchange(account: String, changes: List<SyncItem>, after: Long): SyncBatch {
        val user = this.account.user.value?.id
        check(user == account) { "another account" }
        requests += Request(now(), user, changes, after)
        mostRunning = maxOf(mostRunning, ++running)
        try {
            before()
            val batch = server.exchange(account, changes, after)
            this.after()
            return transform(batch)
        } finally {
            running--
        }
    }
}

internal class MemoryAccount(initial: String? = "ana") : SyncAccount {
    override val user = MutableStateFlow(initial?.let(::userOf))
    var next = "ana"
    var signingOut: suspend () -> Unit = {}
    var signingIn: suspend () -> Unit = {}
    override suspend fun signIn() { signingIn(); user.value = userOf(next) }

    /** The account that a pending sign-in would enter; null when none waits for a code. */
    var pending: String? = null
    var finishing: suspend () -> Unit = {}
    override suspend fun finishSignIn(code: String): Boolean {
        finishing()
        user.value = userOf(pending ?: return false)
        pending = null
        return true
    }
    override suspend fun signOut() { signingOut(); user.value = null }
}

private fun userOf(id: String) = SyncUser(id, "$id@example.com")

internal class MemoryRemovalLog : RemovalLog {
    var removed = emptySet<SyncKey>()
    override suspend fun load() = removed
    var failing = false
    override suspend fun save(removed: Set<SyncKey>) { check(!failing); this.removed = removed }
}

internal class MemorySyncStore : SyncStore {
    var state: SyncState? = null
    val backups = mutableListOf<NotebookContents>()
    /** Called with each state about to be saved; throwing keeps the earlier one. */
    var saving: (SyncState) -> Unit = {}
    override suspend fun load() = state
    override suspend fun save(state: SyncState) { saving(state); this.state = state }
    override suspend fun backUp(contents: NotebookContents) { backups += contents }
}
