package com.maek0s.saveideas.desktop

import com.maek0s.saveideas.application.sync.SignInFailed
import com.maek0s.saveideas.supabase.awaitCode
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

class LoopbackBrowserTest {
    private val sockets = mutableListOf<Socket>()

    @AfterTest
    fun closeSockets() = sockets.forEach(Socket::close)

    /** A sign-in that waits for the browser to come back to [redirect]. */
    private class Waiting(val redirect: URI, val code: Deferred<Result<String>>) {
        val host = "127.0.0.1:${redirect.port}"
    }

    private suspend fun CoroutineScope.signIn(limitMillis: Long = 10_000, connectionMillis: Int = 5_000): Waiting {
        val opened = CompletableDeferred<URI>()
        val browser = LoopbackBrowser(limitMillis, connectionMillis) { opened.complete(it) }
        val code = async(Dispatchers.Default) { runCatching { browser.authorize { it } } }
        return Waiting(withTimeout(5_000) { opened.await() }, code)
    }

    private fun connect(port: Int, host: String = "127.0.0.1"): Socket =
        Socket().also(sockets::add).apply {
            soTimeout = 5_000
            connect(InetSocketAddress(host, port), 1_000)
        }

    /** The whole answer to a request written by hand. */
    private suspend fun Waiting.send(
        target: String,
        method: String = "GET",
        headers: String = "Host: $host\r\n",
    ): String = withContext(Dispatchers.IO) {
        connect(redirect.port).use {
            it.getOutputStream().write("$method $target HTTP/1.1\r\n$headers\r\n".toByteArray())
            it.getInputStream().readBytes().decodeToString()
        }
    }

    private suspend fun Waiting.result(): Result<String> = withTimeout(5_000) { code.await() }

    private suspend fun assertClosed(port: Int) {
        withContext(Dispatchers.IO) { assertFailsWith<IOException> { connect(port) } }
    }

    @Test
    fun theCodeComesBackToThisDevice() = runBlocking<Unit> {
        val waiting = signIn()
        val address = waiting.redirect
        assertEquals("http", address.scheme)
        assertEquals("127.0.0.1", address.host)
        assertTrue(Regex("/auth-callback/[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}").matches(address.path))
        // Another address of this same device.
        withContext(Dispatchers.IO) { assertFailsWith<IOException> { connect(address.port, "127.0.0.2") } }

        val answer = waiting.send("${address.path}?code=code-secret")

        assertEquals("code-secret", waiting.result().getOrThrow())
        assertTrue(answer.startsWith("HTTP/1.1 200 "))
        assertContains(answer, "Cache-Control: no-store")
        assertContains(answer, "Ya puedes cerrar esta ventana.")
        listOf("secret", "http:", "https:", "src=", "href=").forEach { assertFalse(it in answer, it) }
        assertClosed(address.port)
    }

    @Test
    fun everySignInHasItsOwnPath() = runBlocking<Unit> {
        val first = signIn()
        val second = signIn()

        assertNotEquals(first.redirect.path, second.redirect.path)
        listOf(first, second).forEach { it.code.cancelAndJoin() }
    }

    @Test
    fun otherRequestsAreRejectedAndItGoesOnWaiting() = runBlocking<Unit> {
        val waiting = signIn()
        val path = waiting.redirect.path
        val good = "$path?code=code-secret"

        val answers = listOf(
            waiting.send("/favicon.ico"),
            waiting.send("/?code=code-secret"),
            waiting.send("$path/more?code=code-secret"),
            waiting.send(path),
            waiting.send("$path?code=one&code=two"),
            waiting.send(good, method = "POST"),
            waiting.send(good, method = "HEAD"),
            waiting.send(good, headers = ""),
            waiting.send(good, headers = "Host: example.com\r\n"),
            waiting.send(good, headers = "Host: localhost:${waiting.redirect.port}\r\n"),
            waiting.send(good, headers = "Host: ${waiting.host}\r\nHost: example.com\r\n"),
            waiting.send("not a request"),
        )

        answers.forEach { assertTrue(it.startsWith("HTTP/1.1 400 "), it) }
        assertFalse(waiting.code.isCompleted)
        waiting.send(good)
        assertEquals("code-secret", waiting.result().getOrThrow())
    }

    @Test
    fun aRefusalEndsTheSignIn() = runBlocking<Unit> {
        val waiting = signIn()

        val answer = waiting.send("${waiting.redirect.path}?error=access_denied&error_description=secret")

        val error = waiting.result().exceptionOrNull()
        assertTrue(error is SignInFailed)
        assertEquals("Google no ha autorizado el acceso.", error.message)
        assertContains(answer, "Google no ha autorizado el acceso.")
        assertFalse("secret" in answer)
        assertClosed(waiting.redirect.port)
    }

    @Test
    fun aBrowserThatLeavesBeforeItsPageDoesNotLoseTheCode() = runBlocking<Unit> {
        LoopbackServer(5_000).use { server ->
            val redirect = URI(server.address)
            val request = "GET ${redirect.path}?code=code-secret HTTP/1.1\r\nHost: ${redirect.authority}\r\n\r\n"
            val gone = object : Socket() {
                override fun setSoTimeout(timeout: Int) = Unit
                override fun getInputStream() = request.byteInputStream()
                override fun getOutputStream() = throw IOException("The browser left.")
            }

            server.attend(gone)

            assertEquals("code-secret", server.answer.awaitCode(100))
        }
    }

    @Test
    fun silentAndSlowConnectionsDoNotBlockTheBrowser() = runBlocking<Unit> {
        val waiting = signIn()
        withContext(Dispatchers.IO) {
            repeat(100) { connect(waiting.redirect.port) }
            connect(waiting.redirect.port).getOutputStream().write("GET ${waiting.redirect.path}".toByteArray())
        }

        waiting.send("${waiting.redirect.path}?code=code-secret")

        assertEquals("code-secret", waiting.result().getOrThrow())
    }

    @Test
    fun aConnectionThatNeverEndsIsClosed() = runBlocking<Unit> {
        val waiting = signIn(connectionMillis = 100)

        withContext(Dispatchers.IO) { assertEquals(-1, connect(waiting.redirect.port).getInputStream().read()) }

        waiting.code.cancelAndJoin()
    }

    @Test
    fun aRequestWithoutEndIsNotKept() = runBlocking<Unit> {
        val waiting = signIn()

        withContext(Dispatchers.IO) {
            val connection = connect(waiting.redirect.port)
            val line = "X: ${"x".repeat(1_000)}\r\n".toByteArray()
            // Fails when the other side stops reading and closes.
            assertFailsWith<IOException> {
                connection.getOutputStream().write("GET / HTTP/1.1\r\n".toByteArray())
                repeat(20_000) { connection.getOutputStream().write(line) }
            }
        }

        waiting.send("${waiting.redirect.path}?code=code-secret")
        assertEquals("code-secret", waiting.result().getOrThrow())
    }

    @Test
    fun theWaitEndsOnItsOwn() = runBlocking<Unit> {
        val waiting = signIn(limitMillis = 100)

        assertTrue(waiting.result().exceptionOrNull() is SignInFailed)

        assertClosed(waiting.redirect.port)
    }

    @Test
    fun cancellingClosesThePort() = runBlocking<Unit> {
        val waiting = signIn()

        waiting.code.cancelAndJoin()

        assertClosed(waiting.redirect.port)
    }

    @Test
    fun aBrowserThatDoesNotOpenIsAClearError() = runBlocking<Unit> {
        var port = 0
        val browser = LoopbackBrowser {
            port = it.port
            throw IOException("no browser")
        }

        val error = assertFailsWith<SignInFailed> { withTimeout(5_000) { browser.authorize { it } } }

        assertEquals("No se ha podido abrir el navegador.", error.message)
        assertClosed(port)
    }
}
