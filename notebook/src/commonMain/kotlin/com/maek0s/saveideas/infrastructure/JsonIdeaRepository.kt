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
import okio.Path

private const val CURRENT_SCHEMA = 6

/** The format of a notebook without unfinished ideas, which versions before them can still open. */
private const val BASE_SCHEMA = 5

class JsonIdeaRepository(
    private val directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : IdeaRepository {
    private val file = directory / "notebook.json"
    private val temporary = directory / "notebook.tmp"
    private val json = Json { encodeDefaults = true }

    override suspend fun load(): NotebookContents = withContext(Dispatchers.IO) {
        if (!fileSystem.exists(file)) return@withContext NotebookContents()
        val notebook = fileSystem.read(file) { json.decodeFromString<StoredNotebook>(readUtf8()) }
        check(notebook.schema in 1..CURRENT_SCHEMA) { "Formato de cuaderno incompatible." }
        NotebookContents(notebook.ideas, notebook.categories, notebook.projects, notebook.settings)
    }

    override suspend fun replace(contents: NotebookContents) = withContext(Dispatchers.IO) {
        fileSystem.createDirectories(directory)
        try {
            val schema = if (contents.ideas.any { it.unfinished }) CURRENT_SCHEMA else BASE_SCHEMA
            val notebook = StoredNotebook(schema, contents.ideas, contents.categories, contents.projects, contents.settings)
            fileSystem.write(temporary) { writeUtf8(json.encodeToString(notebook)) }
            fileSystem.atomicMove(temporary, file)
        } finally {
            fileSystem.delete(temporary)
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
}
