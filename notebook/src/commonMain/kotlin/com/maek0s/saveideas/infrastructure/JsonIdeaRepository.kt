package com.maek0s.saveideas.infrastructure

import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.domain.Idea
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

class JsonIdeaRepository(
    private val directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : IdeaRepository {
    private val file = directory / "notebook.json"
    private val temporary = directory / "notebook.tmp"
    private val json = Json { encodeDefaults = true }

    override suspend fun list(): List<Idea> = withContext(Dispatchers.IO) {
        if (!fileSystem.exists(file)) return@withContext emptyList()
        val notebook = fileSystem.read(file) { json.decodeFromString<StoredNotebook>(readUtf8()) }
        check(notebook.schema == 1) { "Formato de cuaderno incompatible." }
        notebook.ideas
    }

    override suspend fun replace(ideas: List<Idea>) = withContext(Dispatchers.IO) {
        fileSystem.createDirectories(directory)
        try {
            fileSystem.write(temporary) { writeUtf8(json.encodeToString(StoredNotebook(1, ideas))) }
            fileSystem.atomicMove(temporary, file)
        } finally {
            fileSystem.delete(temporary)
        }
    }

    @Serializable
    private data class StoredNotebook(val schema: Int, val ideas: List<Idea>)
}
