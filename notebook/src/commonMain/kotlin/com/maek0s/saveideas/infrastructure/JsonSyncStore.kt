package com.maek0s.saveideas.infrastructure

import com.maek0s.saveideas.application.sync.SyncState
import com.maek0s.saveideas.application.sync.SyncStore
import com.maek0s.saveideas.domain.NotebookContents
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

/** Keeps the synchronization state next to the notebook of [JsonIdeaRepository], in the same [directory]. */
class JsonSyncStore(
    directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : SyncStore {
    private val file = directory / "sync.json"
    private val backup = directory / "notebook-before-sync.json"
    private val json = Json { encodeDefaults = true }

    override suspend fun load(): SyncState? = withContext(Dispatchers.IO) {
        if (!fileSystem.exists(file)) return@withContext null
        val text = fileSystem.read(file) { readUtf8() }
        try {
            json.decodeFromString<SyncState>(text)
        } catch (_: SerializationException) {
            null
        }
    }

    override suspend fun save(state: SyncState) = withContext(Dispatchers.IO) {
        fileSystem.replaceText(file, json.encodeToString(state))
    }

    override suspend fun backUp(contents: NotebookContents) = withContext(Dispatchers.IO) {
        fileSystem.replaceText(backup, encodeNotebook(contents))
    }
}
