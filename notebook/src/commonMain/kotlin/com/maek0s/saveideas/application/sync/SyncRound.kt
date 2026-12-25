package com.maek0s.saveideas.application.sync

import com.maek0s.saveideas.application.SyncableNotebook
import com.maek0s.saveideas.domain.NotebookContents
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val REQUEST_ITEMS = 100
private const val REQUEST_BYTES = 1_048_576

/** More than the names, numbers and punctuation around the data and the id of an item, and around all of them. */
private const val ITEM_OVERHEAD = 200

// The server accepts 262144, but it counts the spaces that PostgreSQL adds to the data.
private const val ITEM_BYTES = 240_000

private val TEXT_FIELDS = setOf("title", "details")

/** The changes that go in the next request and the title of one that cannot go because of its size. */
internal class OutgoingChanges(val request: List<SyncItem>, val tooLongTitle: String?)

/**
 * False when something known is missing from [notebook] and nobody removed it: the notebook was lost or replaced by an
 * older one, so this state says nothing about it.
 */
internal fun SyncState.belongsTo(notebook: SyncableNotebook): Boolean =
    (liveKeys() - notebook.removed - notebook.contents.syncKeys()).isEmpty()

/** Only what was removed is deleted from the server; anything else that is missing is left there. */
internal fun SyncState.pendingIn(notebook: SyncableNotebook): List<SyncItem> =
    pendingChanges(notebook.contents, knownByKey()).filter { it.data != null || it.key in notebook.removed }

internal fun SyncState.outgoingIn(notebook: SyncableNotebook): OutgoingChanges {
    val request = mutableListOf<SyncItem>()
    var tooLongTitle: String? = null
    var bytes = 0
    for (change in pendingIn(notebook)) {
        val size = change.data?.toString()?.encodeToByteArray()?.size ?: 0
        if (size > ITEM_BYTES) {
            if (tooLongTitle == null) tooLongTitle = change.title()
        } else {
            bytes += size + change.key.id.encodeToByteArray().size + ITEM_OVERHEAD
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

internal fun SyncState.liveKeys(): Set<SyncKey> = known.filter { it.data != null }.mapTo(mutableSetOf(), SyncItem::key)

/** The items of [batch] this device never had: neither known nor its own changes coming back. */
internal fun SyncState.arrivingIn(batch: SyncBatch): Set<SyncKey> {
    val own = liveKeys() + sent.map(SyncItem::key)
    return batch.items.filter { it.data != null }.map(SyncItem::key).toSet() - own
}

/** The versions to compare [local] and the items of [batch] with, so that an own change is not taken for another's. */
internal fun SyncState.baseFor(local: NotebookContents, batch: SyncBatch): Map<SyncKey, SyncItem> {
    val here = local.syncData()
    val known = knownByKey()
    val sentData = sent.groupBy(SyncItem::key, SyncItem::data)
    // Each accepted change takes one version, and only the last one of each item arrives.
    val overwritten = batch.cursor - cursor - batch.items.count { it.version > cursor }
    val common = batch.items.mapNotNull { item ->
        commonVersion(known[item.key], sentData[item.key].orEmpty(), here[item.key], item, overwritten)
    }
    return known - batch.items.map(SyncItem::key).toSet() + common.associateBy(SyncItem::key)
}

/** [overwritten] counts the versions, of any item, that nobody will receive: a sent one may be among them. */
private fun commonVersion(
    known: SyncItem?,
    sent: List<JsonObject?>,
    local: JsonObject?,
    received: SyncItem,
    overwritten: Long,
): SyncItem? {
    // The server has what this device sent, a deletion included: whatever differs here was changed later.
    if (received.data in sent) return received
    val before = known?.data
    val there = received.data
    if (before == null || there == null) return known
    // The deletion may have been stored and undone by another device, even with the same data as before.
    if (local == null && null in sent && overwritten > 0) return null
    // Another device changed it too, maybe after receiving what was sent from here.
    return known.copy(data = JsonObject(before.mapValues { (field, value) ->
        val sentValues = sent.mapNotNull { it?.get(field) }.filter { it != value }
        val valueHere = local?.get(field)
        val valueThere = there[field]
        // Someone may have written again there the text that was before a sent one or, if more than the sent one
        // was overwritten, that same text.
        val writtenAgain = sentValues.isNotEmpty() && valueThere == value && overwritten > 0 ||
            valueThere in sentValues && overwritten > 1
        when {
            field in TEXT_FIELDS && valueHere != null && valueHere != valueThere && writtenAgain ->
                differentFrom(valueHere, valueThere)
            valueThere in sentValues -> valueThere ?: value
            // Sent and then put back as it was: that is a change too.
            valueHere == value -> sentValues.lastOrNull() ?: value
            else -> value
        }
    }))
}

/** A text that is neither of them, so that both count as changed and the merge keeps the two. */
private fun differentFrom(one: JsonElement, other: JsonElement?) = JsonPrimitive("$one\n$other")

private fun SyncState.knownByKey(): Map<SyncKey, SyncItem> = known.associateBy(SyncItem::key)

private fun SyncItem.title(): String = (data?.get("title") ?: data?.get("name"))?.jsonPrimitive?.contentOrNull.orEmpty()
