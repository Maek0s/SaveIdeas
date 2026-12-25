package com.maek0s.saveideas.desktop

import com.maek0s.saveideas.supabase.SessionVault
import com.sun.jna.platform.win32.Crypt32Util
import com.sun.jna.platform.win32.WinCrypt.CRYPTPROTECT_UI_FORBIDDEN
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Keeps the session in `session.bin`, which Windows (DPAPI) only decrypts for this user in this computer. */
internal class WindowsVault(private val directory: Path) : SessionVault {
    private val file = directory.resolve("session.bin")
    private val temporary = directory.resolve("session.tmp")

    override suspend fun read(): String? = withContext(Dispatchers.IO) {
        try {
            Crypt32Util.cryptUnprotectData(Files.readAllBytes(file), CRYPTPROTECT_UI_FORBIDDEN).decodeToString()
        } catch (_: Exception) {
            null
        } catch (_: LinkageError) {
            null // JNA could not be loaded; the notebook must open all the same.
        }
    }

    override suspend fun write(text: String): Unit = withContext(Dispatchers.IO) {
        val encrypted = try {
            Crypt32Util.cryptProtectData(text.encodeToByteArray(), CRYPTPROTECT_UI_FORBIDDEN)
        } catch (_: LinkageError) {
            throw IOException("Windows data protection is not available")
        }
        Files.createDirectories(directory)
        try {
            Files.write(temporary, encrypted)
            Files.move(temporary, file, ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }

    override suspend fun clear(): Unit = withContext(Dispatchers.IO) {
        try {
            Files.deleteIfExists(file)
        } finally {
            Files.deleteIfExists(temporary)
        }
    }
}
