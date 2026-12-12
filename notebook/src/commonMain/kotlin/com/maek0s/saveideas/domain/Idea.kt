package com.maek0s.saveideas.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class Idea(
    val id: String,
    val title: String,
    val details: String,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val categoryIds: List<String> = emptyList(),
    // Keep previously stored labels when an existing idea is rewritten.
    @SerialName("tags") internal val legacyTags: List<String> = emptyList(),
)

data class IdeaDraft(
    val title: String,
    val details: String,
    val categoryIds: List<String> = emptyList(),
)

private val accentGroups = mapOf(
    'a' to "áàâäãå",
    'e' to "éèêë",
    'i' to "íìîï",
    'o' to "óòôöõ",
    'u' to "úùûü",
)

internal fun String.searchKey(): String = lowercase().map { char ->
    accentGroups.entries.firstOrNull { char in it.value }?.key ?: char
}.joinToString("")

fun filterIdeas(
    ideas: List<Idea>,
    query: String,
    favoritesOnly: Boolean,
    categoryId: String? = null,
): List<Idea> {
    val terms = query.searchKey().split(Regex("\\s+")).filter(String::isNotEmpty)
    return ideas.asSequence()
        .filter { !favoritesOnly || it.favorite }
        .filter { categoryId == null || categoryId in it.categoryIds }
        .filter { idea ->
            if (terms.isEmpty()) return@filter true
            val searchable = "${idea.title} ${idea.details}".searchKey()
            terms.all(searchable::contains)
        }
        .sortedByDescending(Idea::updatedAt)
        .toList()
}
