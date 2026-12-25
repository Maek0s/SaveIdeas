package com.maek0s.saveideas.github

import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.ProposalKeyRejected
import com.maek0s.saveideas.application.ProposalSettings
import com.maek0s.saveideas.claude.KeyCipher
import com.maek0s.saveideas.claude.KeyFile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import okio.FileSystem
import okio.Path

/** Classic tokens (ghp_) are left out: they cannot be limited to reading proposals. */
private val FINE_GRAINED_TOKEN = Regex("""^github_pat_[A-Za-z0-9_]+$""")

/** The GitHub key that reads the change proposals, which is only written to disk encrypted. */
internal class GitHubKey(
    directory: Path,
    private val cipher: KeyCipher,
    fileSystem: FileSystem = FileSystem.SYSTEM,
) : ProposalSettings {
    private val file = KeyFile(directory, "github-key", cipher, fileSystem)
    private val savedKey = MutableStateFlow(false)

    /** Also true when the stored key can no longer be decrypted: [read] then reports that it must be replaced. */
    override val saved: StateFlow<Boolean> = savedKey.asStateFlow()

    suspend fun load() = file.use {
        savedKey.value = try {
            stored() != null
        } catch (_: Exception) {
            false
        }
    }

    /** Null when no key is stored. Throws [ProposalKeyRejected] when it is damaged or cannot be decrypted. */
    suspend fun read(): String? = file.use {
        val encrypted = stored() ?: return@use null
        file.decrypt(encrypted)?.takeIf(FINE_GRAINED_TOKEN::matches) ?: throw ProposalKeyRejected()
    }

    override suspend fun save(key: String) = file.use {
        val newKey = key.trim()
        if (!FINE_GRAINED_TOKEN.matches(newKey)) {
            throw InvalidConnection("Pega un token de acceso detallado de GitHub. Empieza por github_pat_.")
        }
        val encrypted = cipher.encrypt(newKey).base64()
        file.write(buildJsonObject { put("key", encrypted) })
        savedKey.value = true
    }

    override suspend fun clear() = file.use {
        file.delete()
        savedKey.value = false
    }

    private fun stored(): ByteString? {
        val json = try {
            file.read()
        } catch (_: IllegalArgumentException) {
            throw ProposalKeyRejected()
        } ?: return null
        val key = json["key"] as? JsonPrimitive
        return key?.takeIf { it.isString }?.content?.decodeBase64() ?: throw ProposalKeyRejected()
    }
}
