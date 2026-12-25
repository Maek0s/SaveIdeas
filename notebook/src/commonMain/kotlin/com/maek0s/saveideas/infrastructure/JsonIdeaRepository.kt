package com.maek0s.saveideas.infrastructure

import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.NotebookSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.IOException
import okio.Path

private const val CURRENT_SCHEMA = 5
internal const val NOTEBOOK_FILE = "notebook.json"

private val json = Json { encodeDefaults = true }

class JsonIdeaRepository(
    private val directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : IdeaRepository {
    private val file = directory / NOTEBOOK_FILE

    override suspend fun load(): NotebookContents = withContext(Dispatchers.IO) {
        if (!fileSystem.exists(file)) return@withContext NotebookContents()
        val notebook = fileSystem.read(file) { json.decodeFromString<StoredNotebook>(readUtf8()) }
        check(notebook.schema in 1..CURRENT_SCHEMA) { "Formato de cuaderno incompatible." }
        NotebookContents(notebook.ideas, notebook.categories, notebook.projects, notebook.settings)
    }

    override suspend fun replace(contents: NotebookContents) = withContext(Dispatchers.IO) {
        if (!fileSystem.exists(file)) forgetSyncState()
        fileSystem.replaceText(file, encodeNotebook(contents))
    }

    /** The state of a lost notebook would make everything missing in the new one look deleted by the user. */
    private fun forgetSyncState() {
        try {
            fileSystem.delete(directory / SYNC_STATE_FILE)
        } catch (_: IOException) {
            // Synchronization never prevents saving.
        }
    }
}

internal fun encodeNotebook(contents: NotebookContents): String =
    json.encodeToString(StoredNotebook(CURRENT_SCHEMA, contents.ideas, contents.categories, contents.projects, contents.settings))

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
