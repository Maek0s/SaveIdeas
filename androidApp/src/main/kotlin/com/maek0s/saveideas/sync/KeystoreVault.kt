package com.maek0s.saveideas.sync

import com.maek0s.saveideas.claude.KeyCipher
import com.maek0s.saveideas.claude.KeyFile
import com.maek0s.saveideas.supabase.SessionVault
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okio.ByteString.Companion.decodeBase64
import okio.FileSystem
import okio.Path

/** Keeps the session of the synchronization in a private file encrypted with [cipher]. */
internal class KeystoreVault(
    directory: Path,
    private val cipher: KeyCipher,
    fileSystem: FileSystem = FileSystem.SYSTEM,
) : SessionVault {
    private val file = KeyFile(directory, "sync-session", cipher, fileSystem)

    override suspend fun read(): String? = file.use {
        try {
            file.read()?.getValue("session")?.jsonPrimitive?.content?.decodeBase64()?.let(file::decrypt)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun write(text: String) = file.use {
        val encrypted = cipher.encrypt(text).base64()
        file.write(buildJsonObject { put("session", encrypted) })
    }

    override suspend fun clear() = file.use { file.delete() }
}
