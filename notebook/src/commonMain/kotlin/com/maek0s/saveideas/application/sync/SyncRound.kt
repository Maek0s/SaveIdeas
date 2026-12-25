package com.maek0s.saveideas.application.sync

import com.maek0s.saveideas.domain.NotebookContents
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val REQUEST_ITEMS = 100
private const val REQUEST_BYTES = 1_048_576

// The server accepts 262144, but it counts the spaces that PostgreSQL adds to the data.
private const val ITEM_BYTES = 240_000

/** The changes that go in the next request and the title of one that cannot go because of its size. */
internal class OutgoingChanges(val request: List<SyncItem>, val tooLongTitle: String?)

internal fun SyncState.pendingIn(contents: NotebookContents): List<SyncItem> = pendingChanges(contents, knownByKey())

internal fun SyncState.outgoingIn(contents: NotebookContents): OutgoingChanges {
    val request = mutableListOf<SyncItem>()
    var tooLongTitle: String? = null
    var bytes = 0
    for (change in pendingIn(contents)) {
        val size = change.data?.toString()?.encodeToByteArray()?.size ?: 0
        if (size > ITEM_BYTES) {
            if (tooLongTitle == null) tooLongTitle = change.title()
        } else {
            bytes += size
            if (request.size == REQUEST_ITEMS || bytes > REQUEST_BYTES) break
            request += change
        }
    }
    return OutgoingChanges(request, tooLongTitle)
}

/** Remembers [request] next to the earlier changes with no answer: the server may have stored any of them. */
internal fun SyncState.sending(request: List<SyncItem>): SyncState = copy(sent = (sent + request).distinct())

/** An item sent as known that is missing from [batch] no longer exists in the server; it must go again as new. */
internal fun SyncState.withoutLost(request: List<SyncItem>, batch: SyncBatch): SyncState {
    val answered = batch.items.mapTo(mutableSetOf(), SyncItem::key)
    val lost = request.filter { it.version > 0 && it.key !in answered }.mapTo(mutableSetOf(), SyncItem::key)
    return copy(known = known.filterNot { it.key in lost })
}

internal fun SyncState.received(batch: SyncBatch): SyncState = copy(
    cursor = batch.cursor,
    known = (knownByKey() + batch.items.associateBy(SyncItem::key)).values.toList(),
    sent = emptyList(),
)

/** The versions to compare [local] and the received [items] with, so that an own change is not taken for another's. */
internal fun SyncState.baseFor(local: NotebookContents, items: List<SyncItem>): Map<SyncKey, SyncItem> {
    val here = local.syncData()
    val known = knownByKey()
    val sentData = sent.groupBy(SyncItem::key, SyncItem::data)
    return known + items.mapNotNull { item ->
        commonVersion(known[item.key], sentData[item.key].orEmpty(), here[item.key], item)
    }.associateBy(SyncItem::key)
}

private fun commonVersion(known: SyncItem?, sent: List<JsonObject?>, local: JsonObject?, received: SyncItem): SyncItem? {
    // The server has what this device sent, a deletion included: whatever differs here was changed later.
    if (received.data in sent) return received
    val before = known?.data
    val there = received.data
    if (before == null || there == null) return known
    // Another device changed it too, maybe after receiving what was sent from here.
    return known.copy(data = JsonObject(before.mapValues { (field, value) ->
        val sentValues = sent.mapNotNull { it?.get(field) }.filter { it != value }
        when {
            there[field] in sentValues -> there.getValue(field)
            // Sent and then put back as it was: that is a change too.
            local?.get(field) == value -> sentValues.lastOrNull() ?: value
            else -> value
        }
    }))
}

private fun SyncState.knownByKey(): Map<SyncKey, SyncItem> = known.associateBy(SyncItem::key)

private fun SyncItem.title(): String = (data?.get("title") ?: data?.get("name"))?.jsonPrimitive?.contentOrNull.orEmpty()
