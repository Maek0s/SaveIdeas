package com.maek0s.saveideas.sync

import com.maek0s.saveideas.claude.KeyCipher
import com.maek0s.saveideas.supabase.GoogleBrowser
import com.maek0s.saveideas.supabase.SupabaseConfiguration
import com.maek0s.saveideas.supabase.SupabaseSession
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.FileSystem
import okio.ForwardingFileSystem
import okio.IOException
import okio.Path
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

private const val TEXT = "refresh-secret"

class KeystoreVaultTest {
    private val directory = "/data".toPath()
    private val file = directory / "sync-session.json"
    private val fileSystem = FakeFileSystem()
    private var key: SecretKey? = null

    /** Like the Android Keystore, it creates the key on first use. */
    private val cipher = KeyCipher(
        { key ?: KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it } },
        { key = null },
    )

    private fun vault(files: FileSystem = fileSystem) = KeystoreVault(directory, cipher, files)

    private fun storedText() = fileSystem.read(file) { readUtf8() }

    @Test
    fun storesTheTextEncrypted() = runTest {
        assertNull(vault().read())

        vault().write("before")
        vault().write(TEXT)

        assertEquals(TEXT, vault().read())
        assertFalse(TEXT in storedText())
        assertEquals(listOf(file), fileSystem.list(directory))
    }

    @Test
    fun aLostKeyIsNoSession() = runTest {
        vault().write(TEXT)
        key = null

        assertNull(vault().read())

        vault().write(TEXT)
        assertEquals(TEXT, vault().read())
    }

    @Test
    fun aDamagedFileIsNoSession() = runTest {
        fileSystem.createDirectories(directory)
        listOf("", "{", "[]", "{}", """{"session":null}""", """{"session":{}}""", """{"session":"ñ"}""", """{"session":"AAAA"}""")
            .forEach { text ->
                fileSystem.write(file) { writeUtf8(text) }
                assertNull(vault().read(), text)
            }
    }

    @Test
    fun aFailedWriteKeepsTheEarlierText() = runTest {
        vault().write(TEXT)
        val failingMove = object : ForwardingFileSystem(fileSystem) {
            override fun atomicMove(source: Path, target: Path) = throw IOException("disco lleno")
        }

        assertFailsWith<IOException> { vault(failingMove).write("after") }

        assertEquals(TEXT, vault().read())
    }

    @Test
    fun clearDeletesTheFileAndTheKey() = runTest {
        vault().write(TEXT)

        vault().clear()

        assertNull(vault().read())
        assertNull(key)
        assertEquals(emptyList(), fileSystem.list(directory))
    }

    @Test
    fun aSignInEndsAfterTheSystemClosesTheApp() = runBlocking<Unit> {
        MockWebServer().use { server ->
            server.start()
            val configuration = SupabaseConfiguration("http://localhost:${server.port}", "clave-de-prueba")
            fun session(browser: GoogleBrowser) = SupabaseSession(configuration, vault(), browser, System::currentTimeMillis)
            val opened = CompletableDeferred<Unit>()
            val closed = launch(Dispatchers.Default) {
                session {
                    opened.complete(Unit)
                    awaitCancellation()
                }.signIn()
            }
            opened.await()
            closed.cancelAndJoin()
            assertFalse("verifier" in storedText())
            val verifier = checkNotNull(Regex("\"verifier\":\"([^\"]+)\"").find(checkNotNull(vault().read()))).groupValues[1]
            server.enqueue(
                MockResponse().setBody(
                    """{"access_token":"a","refresh_token":"r","expires_in":3600,"user":{"id":"user-1","email":"persona@example.com"}}""",
                ),
            )

            val restarted = session { error("The browser is not opened again.") }

            assertTrue(restarted.finishSignIn("code-secret"))
            assertEquals("persona@example.com", restarted.user.value?.email)
            assertContains(server.takeRequest().body.readUtf8(), verifier)
        }
    }
}
