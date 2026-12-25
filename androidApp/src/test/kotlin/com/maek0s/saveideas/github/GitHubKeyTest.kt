package com.maek0s.saveideas.github

import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.ProposalKeyRejected
import com.maek0s.saveideas.claude.CLAUDE_KEY_ALIAS
import com.maek0s.saveideas.claude.ClaudeConnection
import com.maek0s.saveideas.claude.ClaudeCredentials
import com.maek0s.saveideas.claude.GITHUB_KEY_ALIAS
import com.maek0s.saveideas.claude.KeyCipher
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

private const val KEY = "github_pat_prueba"
private const val OTHER_KEY = "github_pat_otra_Prueba2"
private const val BAD_KEY = "Pega un token de acceso detallado de GitHub. Empieza por github_pat_."
private const val CLAUDE_ADDRESS = "https://api.anthropic.com/v1/claude_code/routines/trig_prueba/fire"
private const val CLAUDE_KEY = "clave-de-prueba"

class GitHubKeyTest {
    private val directory = "/data".toPath()
    private val file = directory / "github-key.json"
    private val fileSystem = FakeFileSystem()
    private val keyStore = FakeKeyStore()

    /** Creates a key for each alias on first use, like the Android Keystore. */
    private class FakeKeyStore {
        private val keys = mutableMapOf<String, SecretKey>()
        val damaged = mutableSetOf<String>()

        fun key(alias: String): SecretKey {
            if (alias in damaged) throw UnrecoverableKeyException("entrada dañada")
            return keys.getOrPut(alias) { KeyGenerator.getInstance("AES").apply { init(256) }.generateKey() }
        }

        fun cipher(alias: String) = KeyCipher({ key(alias) }, { forget(alias) })

        fun forget(alias: String) {
            damaged -= alias
            keys -= alias
        }

        fun holds(alias: String) = alias in keys
    }

    private fun gitHub(files: FileSystem = fileSystem) = GitHubKey(directory, keyStore.cipher(GITHUB_KEY_ALIAS), files)

    private fun claude() = ClaudeConnection(directory, keyStore.cipher(CLAUDE_KEY_ALIAS), fileSystem)

    private fun storedFiles(): List<Path> = fileSystem.allPaths.filter { fileSystem.metadata(it).isRegularFile }

    private fun writeKeyFile(text: String) {
        fileSystem.createDirectories(directory)
        fileSystem.write(file) { writeUtf8(text) }
    }

    @Test
    fun savesAndReopensTheKeyWithoutWritingIt() = runTest {
        val key = gitHub()
        key.save(KEY)
        assertTrue(key.saved.value)

        val reopened = gitHub()
        reopened.load()

        assertTrue(reopened.saved.value)
        assertEquals(KEY, reopened.read())
        assertEquals(listOf(file), storedFiles())
        assertFalse(fileSystem.read(file) { readUtf8() }.contains(KEY))
    }

    @Test
    fun readsTheKeyBeforeItIsLoaded() = runTest {
        gitHub().save(KEY)

        assertEquals(KEY, gitHub().read())
    }

    @Test
    fun hasNoKeyUntilOneIsSaved() = runTest {
        val key = gitHub()

        key.load()

        assertFalse(key.saved.value)
        assertNull(key.read())
    }

    @Test
    fun trimsThePastedKey() = runTest {
        val key = gitHub()

        key.save(" $KEY\n")

        assertEquals(KEY, key.read())
    }

    @Test
    fun rejectsWhatIsNotAFineGrainedToken() = runTest {
        val key = gitHub()

        listOf("", "  ", "ghp_prueba", "github_pat_", "github_pat_una prueba", "Bearer $KEY", "$KEY\n$KEY").forEach { pasted ->
            val error = assertFailsWith<InvalidConnection>(pasted) { key.save(pasted) }
            assertEquals(BAD_KEY, error.message)
        }
        assertFalse(key.saved.value)
        assertEquals(emptyList(), storedFiles())
    }

    @Test
    fun keepsTheSavedKeyWhenTheNewOneIsRejected() = runTest {
        val key = gitHub()
        key.save(KEY)

        assertFailsWith<InvalidConnection> { key.save("") }

        assertTrue(key.saved.value)
        assertEquals(KEY, key.read())
    }

    @Test
    fun reportsADamagedFileAsARejectedKey() = runTest {
        listOf("{", "", "[]", "{}", """{"key":null}""", """{"key":{}}""", """{"key":"ñ"}""").forEach { text ->
            writeKeyFile(text)
            val key = gitHub()

            key.load()

            assertFalse(key.saved.value, text)
            assertFailsWith<ProposalKeyRejected>(text) { key.read() }
        }
    }

    @Test
    fun reportsALostCipherKeyAsARejectedKey() = runTest {
        gitHub().save(KEY)
        keyStore.forget(GITHUB_KEY_ALIAS)
        val key = gitHub()

        key.load()

        assertTrue(key.saved.value)
        assertFailsWith<ProposalKeyRejected> { key.read() }
    }

    @Test
    fun opensWithoutAKeyWhenTheFileCannotBeRead() = runTest {
        gitHub().save(KEY)
        val unreadable = object : ForwardingFileSystem(fileSystem) {
            override fun source(file: Path) = throw IOException("disco dañado")
        }
        val key = gitHub(unreadable)

        key.load()

        assertFalse(key.saved.value)
        assertFailsWith<IOException> { key.read() }
    }

    @Test
    fun keepsTheEarlierKeyWhenTheNewOneCannotBeWritten() = runTest {
        gitHub().save(KEY)
        val failingMove = object : ForwardingFileSystem(fileSystem) {
            override fun atomicMove(source: Path, target: Path) = throw IOException("disco lleno")
        }
        val key = gitHub(failingMove)
        key.load()

        assertFailsWith<IOException> { key.save(OTHER_KEY) }

        assertTrue(key.saved.value)
        assertEquals(KEY, key.read())
        assertEquals(listOf(file), storedFiles())
    }

    @Test
    fun doesNotAnnounceAFirstKeyThatCouldNotBeWritten() = runTest {
        val failingMove = object : ForwardingFileSystem(fileSystem) {
            override fun atomicMove(source: Path, target: Path) = throw IOException("disco lleno")
        }
        val key = gitHub(failingMove)

        assertFailsWith<IOException> { key.save(KEY) }

        assertFalse(key.saved.value)
        assertEquals(emptyList(), storedFiles())
    }

    @Test
    fun clearsTheFileAndTheCipherKey() = runTest {
        val key = gitHub()
        key.save(KEY)

        key.clear()

        assertFalse(key.saved.value)
        assertNull(key.read())
        assertEquals(emptyList(), storedFiles())
        assertFalse(keyStore.holds(GITHUB_KEY_ALIAS))
    }

    @Test
    fun clearsTheKeyEvenIfTheCipherKeyCannotBeForgotten() = runTest {
        val cipher = KeyCipher({ keyStore.key(GITHUB_KEY_ALIAS) }, { throw KeyStoreException("no disponible") })
        val key = GitHubKey(directory, cipher, fileSystem)
        key.save(KEY)

        key.clear()

        assertFalse(key.saved.value)
        assertEquals(emptyList(), storedFiles())
    }

    @Test
    fun clearingOneConnectionKeepsTheOther() = runTest {
        claude().save(CLAUDE_ADDRESS, CLAUDE_KEY)
        gitHub().save(KEY)

        claude().clear()
        assertEquals(KEY, gitHub().read())

        claude().save(CLAUDE_ADDRESS, CLAUDE_KEY)
        gitHub().clear()
        assertEquals(ClaudeCredentials(CLAUDE_ADDRESS, CLAUDE_KEY), claude().credentials())
    }

    @Test
    fun repairingOneCipherKeyKeepsTheOther() = runTest {
        claude().save(CLAUDE_ADDRESS, CLAUDE_KEY)
        gitHub().save(KEY)

        keyStore.damaged += CLAUDE_KEY_ALIAS
        claude().save(CLAUDE_ADDRESS, CLAUDE_KEY)
        assertEquals(KEY, gitHub().read())

        keyStore.damaged += GITHUB_KEY_ALIAS
        gitHub().save(OTHER_KEY)
        assertEquals(OTHER_KEY, gitHub().read())
        assertEquals(ClaudeCredentials(CLAUDE_ADDRESS, CLAUDE_KEY), claude().credentials())
    }

    @Test
    fun keepsTheAliasThatDecryptsTheStoredClaudeKeys() {
        assertEquals("saveideas.claude", CLAUDE_KEY_ALIAS)
        assertEquals("saveideas.github", GITHUB_KEY_ALIAS)
    }
}
