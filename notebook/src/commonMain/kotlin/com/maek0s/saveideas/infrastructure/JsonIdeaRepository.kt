package com.maek0s.saveideas.infrastructure

import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.domain.Appearance
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.NotebookSettings
import com.maek0s.saveideas.domain.ProjectStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

private const val CURRENT_SCHEMA = 10

/** The format of a notebook without any project with an icon or a chosen color. */
private const val ANSWER_SCHEMA = 9

/** The format of a notebook without any answer of Claude. */
private const val DEVELOPMENT_SCHEMA = 8

/** The format of a notebook without the development of any idea. */
private const val SETTINGS_SCHEMA = 7

/** The format of a notebook without section titles nor a chosen appearance. */
private const val UNFINISHED_SCHEMA = 6

/** The format of a notebook without unfinished ideas, which versions before them can still open. */
private const val BASE_SCHEMA = 5

private val json = Json { encodeDefaults = true }

class JsonIdeaRepository(
    private val directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : IdeaRepository {
    private val file = directory / "notebook.json"

    override suspend fun load(): NotebookContents = withContext(Dispatchers.IO) {
        if (!fileSystem.exists(file)) return@withContext NotebookContents()
        val notebook = fileSystem.read(file) { json.decodeFromString<StoredNotebook>(readUtf8()) }
        check(notebook.schema in 1..CURRENT_SCHEMA) { "Formato de cuaderno incompatible." }
        NotebookContents(notebook.ideas, notebook.categories, notebook.projects, notebook.settings)
    }

    override suspend fun replace(contents: NotebookContents) = withContext(Dispatchers.IO) {
        fileSystem.replaceText(file, encodeNotebook(contents))
    }
}

internal fun encodeNotebook(contents: NotebookContents): String {
    val schema = when {
        contents.projects.any { it.style != ProjectStyle() } -> CURRENT_SCHEMA
        contents.ideas.any { it.answer != null } -> ANSWER_SCHEMA
        contents.ideas.any { it.progress != null } -> DEVELOPMENT_SCHEMA
        contents.settings.sectionTitles.isNotEmpty() || contents.settings.appearance != Appearance.System -> SETTINGS_SCHEMA
        contents.ideas.any { it.unfinished } -> UNFINISHED_SCHEMA
        else -> BASE_SCHEMA
    }
    return json.encodeToString(StoredNotebook(schema, contents.ideas, contents.categories, contents.projects, contents.settings))
}

/** Writes [text] in [file] through a temporary one, so that an interruption never leaves it half written. */
internal fun FileSystem.replaceText(file: Path, text: String) {
    val directory = checkNotNull(file.parent)
    val temporary = directory / "${file.name.removeSuffix(".json")}.tmp"
    createDirectories(directory)
    try {
        write(temporary) { writeUtf8(text) }
        atomicMove(temporary, file)
    } finally {
        delete(temporary)
    }
}

@Serializable
private data class StoredNotebook(
    val schema: Int,
    val ideas: List<Idea>,
    val categories: List<IdeaCategory> = emptyList(),
    val projects: List<IdeaProject> = emptyList(),
    val settings: NotebookSettings = NotebookSettings(),
)
