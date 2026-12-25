package com.maek0s.saveideas.claude

import com.maek0s.saveideas.application.ConnectorSettings
import com.maek0s.saveideas.application.InvalidConnection
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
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
    private val directory: Path,
    private val cipher: KeyCipher,
    private val fileSystem: FileSystem = FileSystem.SYSTEM,
) : ConnectorSettings {
    private val file = directory / "claude-connection.json"
    private val temporary = directory / "claude-connection.tmp"
    private val mutex = Mutex()
    private val savedAddress = MutableStateFlow<String?>(null)
    override val address: StateFlow<String?> = savedAddress.asStateFlow()

    suspend fun load() = onDisk {
        savedAddress.value = stored()?.address?.takeIf(ROUTINE_ADDRESS::matches)
    }

    /** Null when there is no connection or its file or cipher key can no longer be read. */
    suspend fun credentials(): ClaudeCredentials? = onDisk {
        val stored = stored()?.takeIf { ROUTINE_ADDRESS.matches(it.address) } ?: return@onDisk null
        decrypt(stored.key)?.let { ClaudeCredentials(stored.address, it) }
    }

    override suspend fun save(address: String, key: String) = onDisk {
        val newAddress = address.trim()
        if (!ROUTINE_ADDRESS.matches(newAddress)) {
            throw InvalidConnection("Pega la dirección completa de la tarea de Claude, desde https:// hasta /fire.")
        }
        val newKey = key.trim().ifEmpty { stored()?.let { decrypt(it.key) } ?: throw InvalidConnection(MISSING_KEY) }
        if (!PRINTABLE_KEY.matches(newKey)) {
            throw InvalidConnection("La clave no puede tener espacios ni saltos de línea.")
        }
        write(Stored(newAddress, cipher.encrypt(newKey)))
        savedAddress.value = newAddress
    }

    override suspend fun clear() = onDisk {
        fileSystem.delete(temporary)
        fileSystem.delete(file)
        savedAddress.value = null
        try {
            cipher.forgetKey()
        } catch (_: Exception) {
            // Without the files the key protects nothing, and saving a connection replaces a damaged one.
        }
    }

    private suspend fun <T> onDisk(action: () -> T): T = mutex.withLock { withContext(Dispatchers.IO) { action() } }

    private fun stored(): Stored? = try {
        val json = Json.parseToJsonElement(fileSystem.read(file) { readUtf8() }).jsonObject
        json.getValue("key").jsonPrimitive.content.decodeBase64()
            ?.let { Stored(json.getValue("address").jsonPrimitive.content, it) }
    } catch (error: Exception) {
        null
    }

    private fun decrypt(key: ByteString): String? = try {
        cipher.decrypt(key)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        null
    }

    private fun write(stored: Stored) {
        fileSystem.createDirectories(directory)
        try {
            val json = buildJsonObject {
                put("address", stored.address)
                put("key", stored.key.base64())
            }
            fileSystem.write(temporary) { writeUtf8(json.toString()) }
            fileSystem.atomicMove(temporary, file)
        } finally {
            fileSystem.delete(temporary)
        }
    }

    private class Stored(val address: String, val key: ByteString)
}
