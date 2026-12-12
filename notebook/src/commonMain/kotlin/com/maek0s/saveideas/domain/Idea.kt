package com.maek0s.saveideas.domain

import kotlinx.serialization.Serializable

@Serializable
data class Idea(
    val id: String,
    val title: String,
    val details: String,
    val tags: List<String>,
    val favorite: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

data class IdeaDraft(val title: String, val details: String, val tags: String)

private val accentGroups = mapOf(
    'a' to "áàâäãå",
    'e' to "éèêë",
    'i' to "íìîï",
    'o' to "óòôöõ",
    'u' to "úùûü",
)

private fun String.searchKey(): String = lowercase().map { char ->
    accentGroups.entries.firstOrNull { char in it.value }?.key ?: char
}.joinToString("")

fun parseTags(input: String): List<String> =
    input.split(',').map(String::trim).filter(String::isNotEmpty).distinctBy { it.searchKey() }

fun filterIdeas(ideas: List<Idea>, query: String, favoritesOnly: Boolean): List<Idea> {
    val terms = query.searchKey().split(Regex("\\s+")).filter(String::isNotEmpty)
    return ideas.asSequence()
        .filter { !favoritesOnly || it.favorite }
        .filter { idea ->
            if (terms.isEmpty()) return@filter true
            val searchable = "${idea.title} ${idea.details} ${idea.tags.joinToString(" ")}".searchKey()
            terms.all(searchable::contains)
        }
        .sortedByDescending(Idea::updatedAt)
        .toList()
}
