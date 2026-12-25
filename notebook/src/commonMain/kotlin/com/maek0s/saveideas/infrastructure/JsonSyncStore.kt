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

internal const val SYNC_STATE_FILE = "sync.json"

/** Keeps the synchronization state next to the notebook of [JsonIdeaRepository], in the same [directory]. */
class JsonSyncStore(
    private val directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : SyncStore {
    private val file = directory / SYNC_STATE_FILE
    private val backup = directory / "notebook-before-sync.json"
    private val notebook = directory / NOTEBOOK_FILE
    private val json = Json { encodeDefaults = true }

    override suspend fun load(): SyncState? = withContext(Dispatchers.IO) {
        // Without its notebook, everything known would look like deleted by the user.
        if (!fileSystem.exists(file) || !fileSystem.exists(notebook)) return@withContext null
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
