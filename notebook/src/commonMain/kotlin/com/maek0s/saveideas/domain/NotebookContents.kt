package com.maek0s.saveideas.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

@Serializable
data class IdeaCategory(val id: String, val name: String)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class IdeaProject(
    val id: String,
    val name: String,
    // Stored only when chosen, for earlier versions.
    @EncodeDefault(EncodeDefault.Mode.NEVER) val icon: ProjectIcon? = null,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val color: ProjectColor? = null,
) {
    val style: ProjectStyle get() = ProjectStyle(icon, color)
}

data class NotebookContents(
    val ideas: List<Idea> = emptyList(),
    val categories: List<IdeaCategory> = emptyList(),
    val projects: List<IdeaProject> = emptyList(),
    val settings: NotebookSettings = NotebookSettings(),
)

/** A user-provided name for a category or a project was rejected; the message is shown as is. */
open class InvalidName(message: String) : IllegalArgumentException(message)

class InvalidCategoryName(message: String) : InvalidName(message)

class InvalidProjectName(message: String) : InvalidName(message)

internal const val CATEGORY_NAME_LIMIT = 48
internal const val PROJECT_NAME_LIMIT = 48
internal const val SECTION_TITLE_LIMIT = 48

/** The [title] of an idea as the name of its new project, without its number or the last words that do not fit. */
internal fun suggestedProjectName(title: String): String {
    val name = titleWithoutNumber(title)
    if (name.length <= PROJECT_NAME_LIMIT) return name
    return name.take(PROJECT_NAME_LIMIT + 1).substringBeforeLast(' ', name.take(PROJECT_NAME_LIMIT)).trimEnd()
}

internal fun categoryName(input: String, existing: List<IdeaCategory>): String =
    uniqueName(input, existing.map(IdeaCategory::name), CATEGORY_NAME_LIMIT, "la categoría", "una categoría", ::InvalidCategoryName)

internal fun projectName(input: String, existing: List<IdeaProject>): String =
    uniqueName(input, existing.map(IdeaProject::name), PROJECT_NAME_LIMIT, "el proyecto", "un proyecto", ::InvalidProjectName)

internal fun sectionTitle(input: String, existing: List<String>): String =
    uniqueName(input, existing, SECTION_TITLE_LIMIT, "la sección", "una sección", ::InvalidName)

private fun uniqueName(
    input: String,
    existing: List<String>,
    limit: Int,
    definite: String,
    indefinite: String,
    invalid: (String) -> InvalidName,
): String {
    val name = input.trim().replace(Regex("\\s+"), " ")
    if (name.isEmpty()) throw invalid("Escribe un nombre para $definite.")
    if (name.length > limit) throw invalid("Usa un máximo de $limit caracteres.")
    val key = name.searchKey()
    if (existing.any { it.searchKey() == key }) throw invalid("Ya existe $indefinite con ese nombre.")
    return name
}
