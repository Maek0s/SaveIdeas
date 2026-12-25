package com.maek0s.saveideas.claude

import com.maek0s.saveideas.application.ConnectorSettings
import com.maek0s.saveideas.application.InvalidConnection
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import okio.FileSystem
import okio.Path

private val ROUTINE_ADDRESS = Regex("""^https://api\.anthropic\.com/v1/claude_code/routines/trig_[A-Za-z0-9_-]+/fire$""")
private val PRINTABLE_KEY = Regex("""^[\x21-\x7E]+$""")
private const val MISSING_KEY = "Pega la clave de la tarea."

internal data class ClaudeCredentials(val address: String, val key: String) {
    override fun toString() = "ClaudeCredentials(address=$address, key=***)"
}

/** The address of the Claude routine and its key, which is only written to disk encrypted. */
internal class ClaudeConnection(
    directory: Path,
    private val cipher: KeyCipher,
    fileSystem: FileSystem = FileSystem.SYSTEM,
) : ConnectorSettings {
    private val file = KeyFile(directory, "claude-connection", cipher, fileSystem)
    private val savedAddress = MutableStateFlow<String?>(null)
    override val address: StateFlow<String?> = savedAddress.asStateFlow()

    suspend fun load() = file.use {
        savedAddress.value = stored()?.address?.takeIf(ROUTINE_ADDRESS::matches)
    }

    /** Null when there is no connection or its file or cipher key can no longer be read. */
    suspend fun credentials(): ClaudeCredentials? = file.use {
        val stored = stored()?.takeIf { ROUTINE_ADDRESS.matches(it.address) } ?: return@use null
        file.decrypt(stored.key)?.let { ClaudeCredentials(stored.address, it) }
    }

    override suspend fun save(address: String, key: String) = file.use {
        val newAddress = address.trim()
        if (!ROUTINE_ADDRESS.matches(newAddress)) {
            throw InvalidConnection("Pega la dirección completa de la tarea de Claude, desde https:// hasta /fire.")
        }
        val newKey = key.trim().ifEmpty { stored()?.let { file.decrypt(it.key) } ?: throw InvalidConnection(MISSING_KEY) }
        if (!PRINTABLE_KEY.matches(newKey)) {
            throw InvalidConnection("La clave no puede tener espacios ni saltos de línea.")
        }
        val encryptedKey = cipher.encrypt(newKey).base64()
        file.write(
            buildJsonObject {
                put("address", newAddress)
                put("key", encryptedKey)
            },
        )
        savedAddress.value = newAddress
    }

    override suspend fun clear() = file.use {
        file.delete()
        savedAddress.value = null
    }

    private fun stored(): Stored? = try {
        file.read()?.let { json ->
            json.getValue("key").jsonPrimitive.content.decodeBase64()
                ?.let { Stored(json.getValue("address").jsonPrimitive.content, it) }
        }
    } catch (error: Exception) {
        null
    }

    private class Stored(val address: String, val key: ByteString)
}
