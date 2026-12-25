package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.sync.SYNC_FORMAT
import com.maek0s.saveideas.application.sync.SessionExpired
import com.maek0s.saveideas.application.sync.SyncBatch
import com.maek0s.saveideas.application.sync.SyncItem
import com.maek0s.saveideas.application.sync.SyncKey
import com.maek0s.saveideas.application.sync.SyncKind
import com.maek0s.saveideas.application.sync.SyncServer
import com.maek0s.saveideas.application.sync.UpdateRequired
import java.io.IOException
import java.net.HttpURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.long
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val ANSWER_LIMIT = 32L * 1_048_576

private val KINDS = mapOf("project" to SyncKind.Project, "category" to SyncKind.Category, "idea" to SyncKind.Idea)
private val KIND_NAMES = KINDS.entries.associate { (name, kind) -> kind to name }

/** The items of the account in the database, through its function `sync_items`. */
class SupabaseSync internal constructor(
    private val http: SupabaseHttp,
    private val session: SupabaseSession,
) : SyncServer {
    constructor(configuration: SupabaseConfiguration, session: SupabaseSession) : this(SupabaseHttp(configuration), session)

    override suspend fun exchange(account: String, changes: List<SyncItem>, after: Long): SyncBatch {
        val signedIn = session.pinned()
        if (signedIn.user.id != account) throw IOException("Another account is signed in")
        return withContext(Dispatchers.IO) {
            val answer = ask(signedIn, requestFor(changes, after))
            val sent = changes.mapTo(mutableSetOf(), SyncItem::key)
            readAnswer(answer) { batchIn(it, sent, after) }
        }
    }

    private suspend fun ask(signedIn: SignedIn, request: String): String {
        val token = session.accessToken(signedIn)
        var answer = send(signedIn, request, token)
        if (answer.status == HttpURLConnection.HTTP_UNAUTHORIZED) {
            answer = send(signedIn, request, session.accessToken(signedIn, rejected = token))
            if (answer.status == HttpURLConnection.HTTP_UNAUTHORIZED) throw SessionExpired()
        }
        if (answer.status != HttpURLConnection.HTTP_OK) throw IOException("Supabase answered with status ${answer.status}")
        return answer.text
    }

    private suspend fun send(signedIn: SignedIn, request: String, token: String): SupabaseAnswer =
        http.post("/rest/v1/rpc/sync_items", request, ANSWER_LIMIT, token).also { session.checkCurrent(signedIn) }
}

private fun requestFor(changes: List<SyncItem>, after: Long): String = buildJsonObject {
    putJsonArray("p_changes") {
        changes.forEach { change ->
            addJsonObject {
                put("kind", KIND_NAMES.getValue(change.key.kind))
                put("id", change.key.id)
                put("base", change.version)
                put("format", SYNC_FORMAT)
                put("deleted", change.data == null)
                put("data", change.data ?: JsonNull)
            }
        }
    }
    put("p_after", after)
}.toString()

/** Throws [UpdateRequired] or, if the answer is not coherent as a whole, a [RuntimeException]. */
private fun batchIn(answer: JsonObject, sent: Set<SyncKey>, after: Long): SyncBatch {
    val stored = (answer.getValue("items") as JsonArray).map { it as JsonObject }
    // Before anything else: what a newer app wrote may look wrong here.
    if (stored.any(::isNewer)) throw UpdateRequired()
    val cursor = answer.number("cursor")
    require(cursor >= after)
    val items = stored.map(::itemIn)
    require(items.all { it.version in 1..cursor && (it.version > after || it.key in sent) })
    require(items.distinctBy(SyncItem::key).size == items.size)
    // Every change takes a version of its own.
    require(items.distinctBy(SyncItem::version).size == items.size)
    return SyncBatch(items, cursor)
}

private fun isNewer(item: JsonObject): Boolean = item.number("format") > SYNC_FORMAT || item.text("kind") !in KINDS

private fun itemIn(item: JsonObject): SyncItem {
    require(item.number("format") >= 1)
    val id = item.text("id").also { require(it.isNotEmpty()) }
    val deleted = (item.getValue("deleted") as JsonPrimitive).also { require(!it.isString) }.boolean
    val data = item.getValue("data").takeIf { it != JsonNull }?.let { it as JsonObject }
    require(deleted == (data == null))
    return SyncItem(SyncKey(KINDS.getValue(item.text("kind")), id), item.number("version"), data)
}

private fun JsonObject.number(name: String): Long = (getValue(name) as JsonPrimitive).also { require(!it.isString) }.long
