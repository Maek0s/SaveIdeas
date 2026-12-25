package com.maek0s.saveideas.claude

import com.maek0s.saveideas.application.InvalidConnection
import kotlinx.coroutines.test.runTest
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem
import java.security.KeyStoreException
import java.security.UnrecoverableKeyException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val ADDRESS = "https://api.anthropic.com/v1/claude_code/routines/trig_prueba/fire"
private const val OTHER_ADDRESS = "https://api.anthropic.com/v1/claude_code/routines/trig_otra-Prueba_2/fire"
private const val KEY = "clave-de-prueba"
private const val ASK_FOR_KEY = "Pega la clave de la tarea."
private const val BAD_ADDRESS = "Pega la dirección completa de la tarea de Claude, desde https:// hasta /fire."
private const val BAD_KEY = "La clave no puede tener espacios ni saltos de línea."

class ClaudeConnectionTest {
    private val directory = "/data".toPath()
    private val fileSystem = FakeFileSystem()
    private val secretKey = newSecretKey()

    private fun newSecretKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()

    private fun connection(key: SecretKey = secretKey, files: FileSystem = fileSystem) =
        ClaudeConnection(directory, KeyCipher({ key }, {}), files)

    /** A key store whose entry cannot be read until it is forgotten and created again. */
    private inner class DamagedKeyStore(private val repairable: Boolean = true) {
        var forgotten = 0
        private val newKey = newSecretKey()
        val cipher = KeyCipher(
            secretKey = {
                if (forgotten == 0 || !repairable) throw UnrecoverableKeyException("entrada dañada")
                newKey
            },
            forgetKey = { forgotten++ },
        )
    }

    private fun storedFiles(): List<Path> = fileSystem.allPaths.filter { fileSystem.metadata(it).isRegularFile }

    private fun writeConnectionFile(text: String) {
        fileSystem.createDirectories(directory)
        fileSystem.write(directory / "claude-connection.json") { writeUtf8(text) }
    }

    @Test
    fun savesAndReopensTheConnectionWithoutWritingTheKey() = runTest {
        connection().save(ADDRESS, KEY)

        val reopened = connection()
        reopened.load()

        assertEquals(ADDRESS, reopened.address.value)
        assertEquals(ClaudeCredentials(ADDRESS, KEY), reopened.credentials())
        assertTrue(storedFiles().isNotEmpty())
        storedFiles().forEach { path -> assertFalse(fileSystem.read(path) { readUtf8() }.contains(KEY)) }
        assertFalse(reopened.credentials().toString().contains(KEY))
    }

    @Test
    fun keepsTheFileFormatThatPhonesAlreadyHold() = runTest {
        val encryptedKey = KeyCipher({ secretKey }, {}).encrypt(KEY).base64()
        writeConnectionFile("""{"address":"$ADDRESS","key":"$encryptedKey"}""")
        val connection = connection()

        connection.load()

        assertEquals(ADDRESS, connection.address.value)
        assertEquals(ClaudeCredentials(ADDRESS, KEY), connection.credentials())
    }

    @Test
    fun trimsPastedValues() = runTest {
        val connection = connection()
        connection.save(" $ADDRESS\n", " $KEY\n")

        assertEquals(ADDRESS, connection.address.value)
        assertEquals(ClaudeCredentials(ADDRESS, KEY), connection.credentials())
    }

    @Test
    fun keepsTheSavedKeyWhenOnlyTheAddressChanges() = runTest {
        val connection = connection()
        connection.save(ADDRESS, KEY)
        connection.save(OTHER_ADDRESS, "")

        assertEquals(OTHER_ADDRESS, connection.address.value)
        assertEquals(ClaudeCredentials(OTHER_ADDRESS, KEY), connection.credentials())
    }

    @Test
    fun rejectsAddressesThatAreNotAClaudeRoutine() = runTest {
        val addresses = listOf(
            ADDRESS.replace("https://", "http://"),
            ADDRESS.replace("api.anthropic.com", "api.anthropic.com.example.com"),
            ADDRESS.replace("https://", "https://x@"),
            ADDRESS.removeSuffix("/fire"),
            "$ADDRESS?a=1",
            ADDRESS.replace("trig_", "routine_"),
            "",
        )
        val connection = connection()

        addresses.forEach { address ->
            val error = assertFailsWith<InvalidConnection>(address) { connection.save(address, KEY) }
            assertEquals(BAD_ADDRESS, error.message)
        }
        assertNull(connection.address.value)
        assertEquals(emptyList(), storedFiles())
    }

    @Test
    fun rejectsAMissingOrBrokenKey() = runTest {
        val connection = connection()
        val keys = mapOf("" to ASK_FOR_KEY, "Bearer clave" to BAD_KEY, "clave\nde-prueba" to BAD_KEY)

        keys.forEach { (key, message) ->
            val error = assertFailsWith<InvalidConnection>(key) { connection.save(ADDRESS, key) }
            assertEquals(message, error.message)
        }
        assertNull(connection.address.value)
        assertEquals(emptyList(), storedFiles())
    }

    @Test
    fun opensWithoutConnectionWhenTheFileIsDamaged() = runTest {
        writeConnectionFile("{")
        val connection = connection()

        connection.load()

        assertNull(connection.address.value)
        assertNull(connection.credentials())
    }

    @Test
    fun opensWithoutConnectionWhenTheStoredAddressIsNoLongerValid() = runTest {
        writeConnectionFile("""{"address":"https://example.com/fire","key":"AAAA"}""")
        val connection = connection()

        connection.load()

        assertNull(connection.address.value)
        assertNull(connection.credentials())
    }

    @Test
    fun returnsNoCredentialsWhenTheCipherKeyIsLost() = runTest {
        connection().save(ADDRESS, KEY)
        val reopened = connection(key = newSecretKey())

        reopened.load()

        assertEquals(ADDRESS, reopened.address.value)
        assertNull(reopened.credentials())
    }

    @Test
    fun asksForTheKeyWhenTheSavedOneCannotBeDecrypted() = runTest {
        connection().save(ADDRESS, KEY)
        val reopened = connection(key = newSecretKey())

        val error = assertFailsWith<InvalidConnection> { reopened.save(OTHER_ADDRESS, "") }

        assertEquals(ASK_FOR_KEY, error.message)
        assertEquals(ClaudeCredentials(ADDRESS, KEY), connection().credentials())
    }

    @Test
    fun doesNotPublishAnAddressThatCouldNotBeWritten() = runTest {
        val failingMove = object : ForwardingFileSystem(fileSystem) {
            override fun atomicMove(source: Path, target: Path) = throw IOException("disco lleno")
        }
        val connection = connection(files = failingMove)

        assertFailsWith<IOException> { connection.save(ADDRESS, KEY) }

        assertNull(connection.address.value)
        assertEquals(emptyList(), storedFiles())
    }

    @Test
    fun replacesADamagedCipherKeyWhenSavingANewKey() = runTest {
        connection().save(ADDRESS, KEY)
        val store = DamagedKeyStore()
        val connection = ClaudeConnection(directory, store.cipher, fileSystem)

        connection.save(OTHER_ADDRESS, "otra-clave")

        assertEquals(1, store.forgotten)
        assertEquals(ClaudeCredentials(OTHER_ADDRESS, "otra-clave"), connection.credentials())
    }

    @Test
    fun keepsTheSavedConnectionWhenTheCipherKeyCannotBeReplaced() = runTest {
        connection().save(ADDRESS, KEY)
        val store = DamagedKeyStore(repairable = false)
        val connection = ClaudeConnection(directory, store.cipher, fileSystem)
        connection.load()

        assertFailsWith<UnrecoverableKeyException> { connection.save(OTHER_ADDRESS, "otra-clave") }

        assertEquals(1, store.forgotten)
        assertEquals(ADDRESS, connection.address.value)
        assertEquals(ClaudeCredentials(ADDRESS, KEY), connection().credentials())
    }

    @Test
    fun doesNotForgetTheCipherKeyWhenTheSavedKeyIsKept() = runTest {
        connection().save(ADDRESS, KEY)
        val store = DamagedKeyStore()
        val connection = ClaudeConnection(directory, store.cipher, fileSystem)

        val error = assertFailsWith<InvalidConnection> { connection.save(OTHER_ADDRESS, "") }

        assertEquals(ASK_FOR_KEY, error.message)
        assertNull(connection.credentials())
        assertEquals(0, store.forgotten)
    }

    @Test
    fun clearingForgetsTheCipherKeyAfterDeletingTheFiles() = runTest {
        connection().save(ADDRESS, KEY)
        var filesWhenForgotten: List<Path>? = null
        val connection = ClaudeConnection(directory, KeyCipher({ secretKey }, { filesWhenForgotten = storedFiles() }), fileSystem)

        connection.clear()

        assertEquals(emptyList(), filesWhenForgotten)
    }

    @Test
    fun clearsTheConnectionEvenIfTheCipherKeyCannotBeForgotten() = runTest {
        val cipher = KeyCipher({ secretKey }, { throw KeyStoreException("no disponible") })
        val connection = ClaudeConnection(directory, cipher, fileSystem)
        connection.save(ADDRESS, KEY)

        connection.clear()

        assertNull(connection.address.value)
        assertEquals(emptyList(), storedFiles())
    }

    @Test
    fun clearsTheConnection() = runTest {
        val connection = connection()
        connection.save(ADDRESS, KEY)

        connection.clear()

        assertNull(connection.address.value)
        assertNull(connection.credentials())
        assertEquals(emptyList(), storedFiles())
    }
}
