package com.maek0s.saveideas.infrastructure

import com.maek0s.saveideas.application.sync.RemovalLog
import com.maek0s.saveideas.application.sync.SyncKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okio.FileSystem
import okio.Path

/** Keeps the removed items next to the notebook of [JsonIdeaRepository], in the same [directory]. */
class JsonRemovalLog(
    directory: Path,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : RemovalLog {
    private val file = directory / "removed-items.json"

    override suspend fun load(): Set<SyncKey> = withContext(Dispatchers.IO) {
        if (!fileSystem.exists(file)) return@withContext emptySet()
        Json.decodeFromString<Set<SyncKey>>(fileSystem.read(file) { readUtf8() })
    }

    override suspend fun save(removed: Set<SyncKey>) = withContext(Dispatchers.IO) {
        fileSystem.replaceText(file, Json.encodeToString(removed))
    }
}
