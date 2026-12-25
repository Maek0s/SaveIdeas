package com.maek0s.saveideas.desktop

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readBytes
import kotlin.io.path.writeBytes
import kotlin.io.path.writeText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking

private const val TEXT = "refresh-secret ñ €"

class WindowsVaultTest {
    private val directory: Path = Files.createTempDirectory("saveideas-test")
    private val file = directory.resolve("session.bin")
    private val vault = WindowsVault(directory)

    @AfterTest
    fun deleteDirectory() {
        directory.toFile().deleteRecursively()
    }

    private fun storedFiles() = directory.listDirectoryEntries().map { it.name }

    @Test
    fun storesTheTextEncrypted() = runBlocking {
        assertNull(vault.read())

        vault.write("before")
        vault.write(TEXT)

        assertEquals(TEXT, WindowsVault(directory).read())
        assertEquals(listOf("session.bin"), storedFiles())
        assertFalse("secret" in file.readBytes().decodeToString())
    }

    @Test
    fun aDamagedFileIsNoSession() = runBlocking {
        vault.write(TEXT)
        val encrypted = file.readBytes()
        val changed = encrypted.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }

        listOf(ByteArray(0), TEXT.encodeToByteArray(), encrypted.copyOf(encrypted.size / 2), changed).forEach { bytes ->
            file.writeBytes(bytes)
            assertNull(vault.read())
        }

        vault.write(TEXT)
        assertEquals(TEXT, vault.read())
    }

    @Test
    fun aFailedWriteKeepsTheEarlierText() = runBlocking {
        vault.write(TEXT)
        // A directory with something inside cannot be replaced by the temporary file.
        val temporary = directory.resolve("session.tmp").createDirectory()
        temporary.resolve("inside").writeText("")

        assertFailsWith<IOException> { vault.write("after") }

        assertEquals(TEXT, vault.read())
    }

    @Test
    fun clearDeletesTheFile() = runBlocking {
        vault.write(TEXT)
        // What a write that was cut off leaves.
        directory.resolve("session.tmp").writeBytes(file.readBytes())

        vault.clear()
        vault.clear()

        assertEquals(emptyList(), storedFiles())
        assertNull(vault.read())
    }

    @Test
    fun aTemporaryFileThatCannotBeDeletedDoesNotKeepTheSession() = runBlocking {
        vault.write(TEXT)
        val temporary = directory.resolve("session.tmp").createDirectory()
        temporary.resolve("inside").writeText("")

        assertFailsWith<IOException> { vault.clear() }

        assertNull(vault.read())
        assertEquals(listOf("session.tmp"), storedFiles())
    }
}
