package com.maek0s.saveideas.claude

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okio.ByteString
import okio.FileSystem
import okio.Path

/** The private file `[name].json`, which holds a key encrypted with [cipher]. Only touch it inside [use]. */
internal class KeyFile(
    private val directory: Path,
    name: String,
    private val cipher: KeyCipher,
    private val fileSystem: FileSystem,
) {
    private val file = directory / "$name.json"
    private val temporary = directory / "$name.tmp"
    private val mutex = Mutex()

    suspend fun <T> use(action: () -> T): T = mutex.withLock { withContext(Dispatchers.IO) { action() } }

    /** Null when there is no file; throws when it cannot be read ([okio.IOException]) or is not a JSON object. */
    fun read(): JsonObject? {
        if (!fileSystem.exists(file)) return null
        return Json.parseToJsonElement(fileSystem.read(file) { readUtf8() }).jsonObject
    }

    /** Null when the cipher key was lost or is not the one that encrypted [key]. */
    fun decrypt(key: ByteString): String? = try {
        cipher.decrypt(key)
    } catch (_: Exception) {
        null
    }

    /** Replaces the whole file, or leaves the earlier one as it was. */
    fun write(json: JsonObject) {
        fileSystem.createDirectories(directory)
        try {
            fileSystem.write(temporary) { writeUtf8(json.toString()) }
            fileSystem.atomicMove(temporary, file)
        } finally {
            fileSystem.delete(temporary)
        }
    }

    /** Deletes the file and then the cipher key. */
    fun delete() {
        fileSystem.delete(temporary)
        fileSystem.delete(file)
        try {
            cipher.forgetKey()
        } catch (_: Exception) {
            // Without the file the key protects nothing, and saving another one replaces a damaged cipher key.
        }
    }
}
