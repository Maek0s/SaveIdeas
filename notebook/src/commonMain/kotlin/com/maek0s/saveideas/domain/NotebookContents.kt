package com.maek0s.saveideas.domain

import kotlinx.serialization.Serializable

@Serializable
data class IdeaCategory(val id: String, val name: String)

data class NotebookContents(
    val ideas: List<Idea> = emptyList(),
    val categories: List<IdeaCategory> = emptyList(),
)

class InvalidCategoryName(message: String) : IllegalArgumentException(message)

internal const val CATEGORY_NAME_LIMIT = 48

internal fun categoryName(input: String, existing: List<IdeaCategory>): String {
    val name = input.trim().replace(Regex("\\s+"), " ")
    if (name.isEmpty()) throw InvalidCategoryName("Escribe un nombre para la categoría.")
    if (name.length > CATEGORY_NAME_LIMIT) {
        throw InvalidCategoryName("Usa un máximo de $CATEGORY_NAME_LIMIT caracteres.")
    }
    val key = name.searchKey()
    if (existing.any { it.name.searchKey() == key }) {
        throw InvalidCategoryName("Ya existe una categoría con ese nombre.")
    }
    return name
}
