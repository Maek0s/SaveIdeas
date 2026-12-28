package com.maek0s.saveideas.application.sync

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.ProjectStyle
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement

/** Version of the data sent to the server; it changes when an older app could not understand it. */
internal const val SYNC_FORMAT = 1

@Serializable
enum class SyncKind {
    @SerialName("project") Project,
    @SerialName("category") Category,
    @SerialName("idea") Idea,
}

@Serializable
data class SyncKey(val kind: SyncKind, val id: String)

/** An item as the server keeps it; [data] is null when it is deleted. */
@Serializable
data class SyncItem(val key: SyncKey, val version: Long, val data: JsonObject?)

// Unknown fields are rejected: ignoring them would erase them from the server with the next change.
private val json = Json { encodeDefaults = true }

/** The items of the notebook as the server would return them. */
internal fun NotebookContents.syncData(): Map<SyncKey, JsonObject> = buildMap {
    projects.forEach { put(SyncKey(SyncKind.Project, it.id), storable(json.encodeToJsonElement(it))) }
    categories.forEach { put(SyncKey(SyncKind.Category, it.id), storable(json.encodeToJsonElement(it))) }
    ideas.forEach { put(SyncKey(SyncKind.Idea, it.id), storable(json.encodeToJsonElement(it))) }
}

internal fun NotebookContents.syncKeys(): Set<SyncKey> = buildSet {
    projects.forEach { add(SyncKey(SyncKind.Project, it.id)) }
    categories.forEach { add(SyncKey(SyncKind.Category, it.id)) }
    ideas.forEach { add(SyncKey(SyncKind.Idea, it.id)) }
}

/**
 * What the server lacks if it holds [base]: projects and categories, then the ideas that refer to them and
 * finally the deletions.
 */
internal fun pendingChanges(contents: NotebookContents, base: Map<SyncKey, SyncItem>): List<SyncItem> {
    val data = contents.syncData()
    val changed = data.filter { (key, value) -> base[key]?.data != value }
        .map { (key, value) -> SyncItem(key, base[key]?.version ?: 0, value) }
    val deleted = base.values.filter { it.data != null && it.key !in data }.map { it.copy(data = null) }
    return changed + deleted
}

internal fun decodeIdea(key: SyncKey, data: JsonObject): Idea =
    json.decodeFromJsonElement<Idea>(data).also { checkId(key, it.id) }

/** What a project or a category is, apart from its id; a category has no [style]. */
internal data class NamedItem(val name: String, val style: ProjectStyle = ProjectStyle())

internal fun decodeNamed(key: SyncKey, data: JsonObject): NamedItem = when (key.kind) {
    SyncKind.Project -> json.decodeFromJsonElement<IdeaProject>(data).also { checkId(key, it.id) }.run { NamedItem(name, style) }
    SyncKind.Category -> NamedItem(json.decodeFromJsonElement<IdeaCategory>(data).also { checkId(key, it.id) }.name)
    SyncKind.Idea -> error("An idea has no name.")
}

private fun checkId(key: SyncKey, id: String) = check(key.id == id) { "Synchronized data belongs to another item." }

private fun storable(element: JsonElement) = JsonObject((element as JsonObject).mapValues { it.value.withStorableText() })

private fun JsonElement.withStorableText(): JsonElement = when (this) {
    is JsonObject -> storable(this)
    is JsonArray -> JsonArray(map { it.withStorableText() })
    is JsonPrimitive -> if (isString) JsonPrimitive(content.storableText()) else this
}

/** Without NUL and unpaired surrogates: PostgreSQL rejects them, so the item would never stop being pending. */
private fun String.storableText(): String {
    val text = replace("\u0000", "")
    return text.filterIndexed { index, char ->
        when {
            char.isHighSurrogate() -> text.getOrNull(index + 1)?.isLowSurrogate() == true
            char.isLowSurrogate() -> text.getOrNull(index - 1)?.isHighSurrogate() == true
            else -> true
        }
    }
}
