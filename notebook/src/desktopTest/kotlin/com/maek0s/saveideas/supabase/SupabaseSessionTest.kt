package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.sync.SessionExpired
import java.io.IOException
import java.security.MessageDigest
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy

class SupabaseSessionTest {
    private val server = MockWebServer()
    private val vault = MemoryVault()
    private var now = 1_000_000L

    @BeforeTest
    fun startServer() = server.start()

    @AfterTest
    fun stopServer() = server.shutdown()

    /** A new one with the same vault is the app after a restart. */
    private fun session(browser: GoogleBrowser = FakeBrowser()) = SupabaseSession(server.http(), vault, browser) { now }

    private suspend fun signedIn(browser: GoogleBrowser = FakeBrowser()): SupabaseSession {
        server.enqueue(sessionAnswer("1"))
        return session(browser).also { it.signIn() }.also { server.takeRequest() }
    }

    private suspend fun takeRequest(): RecordedRequest = withContext(Dispatchers.IO) {
        checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "No request arrived." }
    }

    private suspend fun waitUntil(condition: () -> Boolean) = withTimeout(5_000) { while (!condition()) delay(5) }

    // Entering

    @Test
    fun signInSendsS256Challenge() = runBlocking<Unit> {
        server.enqueue(sessionAnswer("1"))
        val browser = FakeBrowser()

        val session = session(browser)
        session.signIn()

        val address = checkNotNull(browser.address).toHttpUrl()
        assertEquals("/auth/v1/authorize", address.encodedPath)
        assertEquals("google", address.queryParameter("provider"))
        assertEquals(REDIRECT, address.queryParameter("redirect_to"))
        assertEquals("s256", address.queryParameter("code_challenge_method"))
        assertEquals("select_account", address.queryParameter("prompt"))
        val request = server.takeRequest()
        assertEquals("POST /auth/v1/token?grant_type=pkce HTTP/1.1", request.requestLine)
        assertEquals("clave-de-prueba", request.getHeader("apikey"))
        val body = request.json()
        assertEquals(setOf("auth_code", "code_verifier"), body.keys)
        assertEquals("code-secret", body.getValue("auth_code").jsonPrimitive.content)
        val verifier = body.getValue("code_verifier").jsonPrimitive.content
        assertTrue(Regex("[A-Za-z0-9_-]{43,128}").matches(verifier))
        val hash = MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray())
        assertEquals(
            Base64.getUrlEncoder().withoutPadding().encodeToString(hash),
            address.queryParameter("code_challenge"),
        )
        assertEquals(PERSON, session.user.value)
        assertEquals("access-1", session.accessToken())
    }

    @Test
    fun everySignInHasItsOwnVerifier() = runBlocking {
        val first = FakeBrowser().also { signedIn(it) }
        val second = FakeBrowser().also { signedIn(it) }

        assertNotEquals(first.address, second.address)
    }

    @Test
    fun sessionIsStoredThroughTheVault() = runBlocking {
        signedIn()

        val restarted = session()
        assertNull(restarted.user.value)
        restarted.load()

        assertEquals(PERSON, restarted.user.value)
        assertEquals("access-1", restarted.accessToken())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun withoutAReadableVaultThereIsNoSession() = runBlocking {
        listOf(null, "", "no es JSON", "{}", "[]", """{"userId":"user-1"}""", "[".repeat(60_000)).forEach { text ->
            vault.text = text
            val session = session()

            session.load()

            assertNull(session.user.value)
            assertFailsWith<SessionExpired> { session.accessToken() }
        }
    }

    @Test
    fun anAccountMayHaveNoEmail() = runBlocking {
        listOf("", ""","email":null""").forEach { email ->
            server.enqueue(
                MockResponse().setBody(
                    """{"access_token":"a","refresh_token":"r","expires_in":3600,"user":{"id":"user-1"$email}}""",
                ),
            )
            val session = session()

            session.signIn()

            assertEquals("", session.user.value?.email)
        }
    }

    @Test
    fun anUnexpectedAnswerDoesNotSignIn() = runBlocking {
        val user = """"user":{"id":"user-1","email":"persona@example.com"}"""
        listOf(
            "",
            "no es JSON",
            "[]",
            "{}",
            "[".repeat(60_000),
            """{"access_token":"a","refresh_token":"r","expires_in":3600}""",
            """{"access_token":"a","refresh_token":"r","expires_in":3600,"user":{"id":""}}""",
            """{"access_token":"a","refresh_token":"r","expires_in":3600,"user":{"id":"user-1","email":7}}""",
            """{"access_token":"a","refresh_token":"r","expires_in":0,$user}""",
            """{"access_token":"a","refresh_token":"r","expires_in":"pronto",$user}""",
            """{"access_token":"a","refresh_token":null,"expires_in":3600,$user}""",
            """{"access_token":"","refresh_token":"r","expires_in":3600,$user}""",
            """{"access_token":"a\nb","refresh_token":"r","expires_in":3600,$user}""",
            """{"access_token":"a","refresh_token":"r","expires_in":3600,$user,"more":"${"x".repeat(70_000)}"}""",
        ).forEach { answer ->
            server.enqueue(MockResponse().setBody(answer))
            val session = session()

            assertFailsWith<IOException>(answer.take(80)) { session.signIn() }

            assertNull(session.user.value)
            assertNull(vault.text)
        }
    }

    // Entering when the system closed the app

    @Test
    fun aSignInEndsAfterARestart() = runBlocking<Unit> {
        val browser = FakeBrowser { awaitCancellation() }
        val closed = launch(Dispatchers.Default) { session(browser).signIn() }
        waitUntil { browser.address != null }
        val stored = checkNotNull(vault.text)
        closed.cancelAndJoin()
        vault.text = stored
        now += 9 * 60_000

        server.enqueue(sessionAnswer("1"))
        val restarted = session()
        assertTrue(restarted.finishSignIn("code-secret"))

        assertEquals(PERSON, restarted.user.value)
        val body = server.takeRequest().json()
        assertEquals("code-secret", body.getValue("auth_code").jsonPrimitive.content)
        assertEquals(
            checkNotNull(browser.address).toHttpUrl().queryParameter("code_challenge"),
            challengeOf(body.getValue("code_verifier").jsonPrimitive.content),
        )
        // The same code again has no sign-in to finish.
        assertFalse(restarted.finishSignIn("code-secret"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aCodeNobodyAskedForIsIgnored() = runBlocking {
        val new = session()
        new.finishSignIn("code-secret")
        assertNull(new.user.value)

        val signedIn = signedIn()
        assertFalse(signedIn.finishSignIn("code-secret"))

        assertEquals("access-1", signedIn.accessToken())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aPendingSignInExpires() = runBlocking {
        val browser = FakeBrowser { awaitCancellation() }
        val waiting = launch(Dispatchers.Default) { session(browser).signIn() }
        waitUntil { browser.address != null }
        waiting.cancelAndJoin()
        now += 10 * 60_000 + 1

        val restarted = session()
        restarted.finishSignIn("code-secret")

        assertNull(restarted.user.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aSignInThatEndsBadlyKeepsTheSession() = runBlocking {
        signedIn()
        suspend fun assertSessionKept(session: SupabaseSession) {
            assertEquals(PERSON, session.user.value)
            assertEquals("access-1", session.accessToken())
            assertEquals("access-1", session().also { it.load() }.accessToken())
        }

        val refused = session(FakeBrowser { throw IllegalStateException("Google no ha autorizado el acceso.") })
        refused.load()
        assertFailsWith<IllegalStateException> { refused.signIn() }
        assertSessionKept(refused)
        refused.finishSignIn("code-secret")
        assertEquals(1, server.requestCount)

        server.enqueue(status(400))
        val rejected = session()
        rejected.load()
        assertFailsWith<IOException> { rejected.signIn() }
        assertSessionKept(rejected)

        val browser = FakeBrowser { awaitCancellation() }
        val abandoned = session(browser)
        abandoned.load()
        val waiting = launch(Dispatchers.Default) { abandoned.signIn() }
        waitUntil { browser.address != null }
        assertSessionKept(abandoned)
        waiting.cancelAndJoin()
        assertSessionKept(abandoned)
    }

    @Test
    fun signingOutAlsoEndsASignInInProgress() = runBlocking {
        server.enqueue(sessionAnswer("1").setHeadersDelay(300, TimeUnit.MILLISECONDS))
        val session = session()
        val signIn = async(Dispatchers.Default) { runCatching { session.signIn() } }
        takeRequest()

        session.signOut()

        assertTrue(signIn.await().exceptionOrNull() is IOException)
        assertNull(session.user.value)
        assertNull(vault.text)
    }

    // Two sign-ins at once

    @Test
    fun theFailureOfAnEarlierSignInKeepsTheNewOne() = runBlocking<Unit> {
        val failure = CompletableDeferred<String>()
        val code = CompletableDeferred<String>()
        val answers = ArrayDeque(listOf(failure, code))
        val opened = Channel<Unit>(Channel.UNLIMITED)
        val session = session {
            it(REDIRECT)
            val answer = answers.removeFirst()
            opened.send(Unit)
            answer.await()
        }
        val first = async(Dispatchers.Default) { runCatching { session.signIn() } }
        opened.receive()
        val second = async(Dispatchers.Default) { session.signIn() }
        opened.receive()

        failure.completeExceptionally(IllegalStateException("The window was closed."))
        assertTrue(first.await().exceptionOrNull() is IllegalStateException)
        server.enqueue(sessionAnswer("1"))
        code.complete("code-secret")
        second.await()

        assertEquals(PERSON, session.user.value)
        assertEquals("access-1", session().also { it.load() }.accessToken())
    }

    @Test
    fun aSignInThatStillWaitsOnlyTakesTheCodeOfItsBrowser() = runBlocking<Unit> {
        val opened = CompletableDeferred<Unit>()
        val code = CompletableDeferred<String>()
        val session = session {
            opened.complete(Unit)
            code.await()
        }
        val waiting = async(Dispatchers.Default) { runCatching { session.signIn() } }
        opened.await()
        server.enqueue(sessionAnswer("1"))

        assertFalse(session.finishSignIn("code-other"))
        code.complete("code-secret")

        waiting.await().getOrThrow()
        assertEquals(PERSON, session.user.value)
        assertContains(takeRequest().body.readUtf8(), "code-secret")
        assertEquals("access-1", session.accessToken())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun aSignInWhoseScreenClosedLeavesItsPlaceToTheCode() = runBlocking<Unit> {
        val browser = FakeBrowser { awaitCancellation() }
        val session = session(browser)
        val screen = launch(Dispatchers.Default) { session.signIn() }
        waitUntil { browser.address != null }
        server.enqueue(sessionAnswer("1"))

        screen.cancel()

        assertTrue(session.finishSignIn("code-secret"))
        assertEquals(PERSON, session.user.value)
    }

    // Renewing

    @Test
    fun aTokenIsRenewedInItsLastMinute() = runBlocking<Unit> {
        val session = signedIn()
        now += HOUR - 60_000
        assertEquals("access-1", session.accessToken())
        now += 1
        server.enqueue(sessionAnswer("2"))

        assertEquals("access-2", session.accessToken())

        val request = server.takeRequest()
        assertEquals("POST /auth/v1/token?grant_type=refresh_token HTTP/1.1", request.requestLine)
        assertEquals("clave-de-prueba", request.getHeader("apikey"))
        assertEquals("""{"refresh_token":"refresh-1"}""", request.body.readUtf8())
    }

    @Test
    fun refreshStoresTheNewTokenBeforeUsingIt() = runBlocking {
        val session = signedIn()
        now += HOUR
        server.enqueue(sessionAnswer("2"))
        val writing = CompletableDeferred<String>()
        val finishWriting = CompletableDeferred<Unit>()
        vault.beforeWrite = { text ->
            writing.complete(text)
            finishWriting.await()
        }

        val token = async(Dispatchers.Default) { session.accessToken() }

        assertContains(withTimeout(5_000) { writing.await() }, "refresh-2")
        delay(50)
        assertFalse(token.isCompleted)
        finishWriting.complete(Unit)
        assertEquals("access-2", token.await())
        assertEquals("access-2", session().also { it.load() }.accessToken())
    }

    @Test
    fun aVaultThatFailsDoesNotStopTheSession() = runBlocking {
        vault.beforeWrite = { error("The vault is locked.") }
        val session = signedIn()
        now += HOUR
        server.enqueue(sessionAnswer("2"))

        assertEquals("access-2", session.accessToken())
        assertEquals("access-2", session.accessToken())
        assertEquals(PERSON, session.user.value)
    }

    @Test
    fun twoCallsRefreshOnce() = runBlocking {
        val session = signedIn()
        now += HOUR
        server.enqueue(sessionAnswer("2").setHeadersDelay(100, TimeUnit.MILLISECONDS))

        val tokens = List(5) { async(Dispatchers.Default) { session.accessToken() } }.awaitAll()

        assertEquals(List(5) { "access-2" }, tokens)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aRenewalNobodyWaitsForIsStillStored() = runBlocking {
        val session = signedIn()
        now += HOUR
        server.enqueue(sessionAnswer("2").setHeadersDelay(200, TimeUnit.MILLISECONDS))
        val waiting = launch(Dispatchers.Default) { session.accessToken() }
        takeRequest()

        waiting.cancelAndJoin()

        waitUntil { "refresh-2" in vault.text.orEmpty() }
        assertEquals("access-2", session.accessToken())
        assertEquals(2, server.requestCount)
    }

    @Test
    fun refreshRejected() = runBlocking {
        val session = signedIn()
        now += HOUR
        val stored = vault.text
        listOf(400, 401, 403).forEach { code ->
            server.enqueue(status(code))
            assertFailsWith<SessionExpired>("status $code") { session.accessToken() }
        }

        assertEquals(PERSON, session.user.value)
        assertEquals(stored, vault.text)
    }

    @Test
    fun anOrdinaryFailureKeepsTheSession() = runBlocking {
        val session = signedIn()
        now += HOUR
        listOf(302, 404, 429, 500, 503).forEach { code ->
            server.enqueue(status(code).addHeader("Location", server.url("/other")))
            assertFailsWith<IOException>("status $code") { session.accessToken() }
        }
        assertEquals(6, server.requestCount)
        server.enqueue(sessionAnswer("2", OTHER_PERSON))
        assertFailsWith<IOException> { session.accessToken() }

        server.enqueue(sessionAnswer("2"))
        assertEquals("access-2", session.accessToken())

        now += HOUR
        server.shutdown()
        assertFailsWith<IOException> { session.accessToken() }
        assertEquals(PERSON, session.user.value)
        assertContains(vault.text.orEmpty(), "refresh-2")
    }

    // Leaving

    @Test
    fun signOutEndsTheSessionInTheServer() = runBlocking<Unit> {
        val session = signedIn()
        server.enqueue(MockResponse().setResponseCode(204))

        session.signOut()

        val request = server.takeRequest()
        assertEquals("POST /auth/v1/logout?scope=local HTTP/1.1", request.requestLine)
        assertEquals("Bearer access-1", request.getHeader("Authorization"))
        assertEquals("clave-de-prueba", request.getHeader("apikey"))
        assertNull(session.user.value)
        assertNull(vault.text)
        assertFailsWith<SessionExpired> { session.accessToken() }
    }

    @Test
    fun signOutWithoutNetwork() = runBlocking {
        val session = signedIn()
        server.shutdown()

        session.signOut()

        assertNull(session.user.value)
        assertNull(vault.text)
    }

    @Test
    fun signOutDoesNotWaitForTheServer() = runBlocking<Unit> {
        val session = signedIn()
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        withTimeout(2_000) { session.signOut() }

        assertNull(session.user.value)
        assertEquals("/auth/v1/logout?scope=local", takeRequest().path)
    }

    @Test
    fun signOutRenewsAnExpiredTokenToEndTheSessionInTheServer() = runBlocking<Unit> {
        val session = signedIn()
        now += HOUR
        server.enqueue(sessionAnswer("2"))
        server.enqueue(MockResponse().setResponseCode(204))

        session.signOut()

        assertEquals("""{"refresh_token":"refresh-1"}""", takeRequest().body.readUtf8())
        val request = takeRequest()
        assertEquals("/auth/v1/logout?scope=local", request.path)
        assertEquals("Bearer access-2", request.getHeader("Authorization"))
        assertNull(session.user.value)
        assertNull(vault.text)
    }

    @Test
    fun signOutUsesTheTokenOfARenewalInProgress() = runBlocking<Unit> {
        val session = signedIn()
        now += HOUR
        server.enqueue(sessionAnswer("2").setHeadersDelay(200, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setResponseCode(204))
        val token = async(Dispatchers.Default) { runCatching { session.accessToken() } }
        takeRequest()

        session.signOut()

        assertEquals("Bearer access-2", takeRequest().getHeader("Authorization"))
        assertTrue(token.await().exceptionOrNull() is IOException)
        assertNull(vault.text)
    }

    @Test
    fun signOutTriesARejectedRenewalOnce() = runBlocking<Unit> {
        val session = signedIn()
        now += HOUR
        server.enqueue(status(400))

        session.signOut()

        assertEquals("/auth/v1/token?grant_type=refresh_token", takeRequest().path)
        assertNull(withContext(Dispatchers.IO) { server.takeRequest(200, TimeUnit.MILLISECONDS) })
        assertNull(session.user.value)
    }

    @Test
    fun signOutReportsASessionThatCannotBeDeleted() = runBlocking {
        val session = signedIn()
        vault.failsToClear = true
        server.enqueue(MockResponse().setResponseCode(204))

        assertFailsWith<IOException> { session.signOut() }

        assertNull(session.user.value)
        assertEquals("/auth/v1/logout?scope=local", server.takeRequest().path)
    }

    @Test
    fun aRenewalDoesNotBringBackAClosedSession() = runBlocking {
        val session = signedIn()
        now += HOUR
        server.enqueue(sessionAnswer("2").setHeadersDelay(200, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setResponseCode(204))
        val token = async(Dispatchers.Default) { runCatching { session.accessToken() } }
        takeRequest()

        session.signOut()

        assertTrue(token.await().exceptionOrNull() is IOException)
        assertNull(session.user.value)
        assertNull(vault.text)
    }

    // Secrets

    @Test
    fun failuresNeverContainTokens() = runBlocking {
        val failures = mutableListOf<Throwable>()
        suspend fun collect(action: suspend () -> Unit) {
            failures += checkNotNull(runCatching { action() }.exceptionOrNull())
        }
        server.enqueue(MockResponse().setBody("""{"access_token":"access-secret","refresh_token":"refresh-secret""""))
        collect { session().signIn() }
        server.enqueue(MockResponse().setResponseCode(400).setBody("code-secret"))
        collect { session().signIn() }

        val session = signedIn()
        now += HOUR
        listOf(
            status(400),
            status(500),
            MockResponse().setBody("""{"access_token":"access-secret\n","refresh_token":"refresh-secret"}"""),
        ).forEach {
            server.enqueue(it)
            collect { session.accessToken() }
        }
        // A character that no header admits: Java quotes the whole header in its complaint.
        vault.text = checkNotNull(vault.text).replace("access-1", "access-secret\\n1")
        now -= HOUR
        val damaged = session().also { it.load() }
        collect { SupabaseSync(server.http(), damaged).exchange(PERSON.id, emptyList(), 0) }
        server.shutdown()
        now += HOUR
        collect { session.accessToken() }

        failures.forEach { failure ->
            val text = failure.stackTraceToString()
            listOf("secret", "access-1", "refresh-1", "clave-de-prueba").forEach { assertFalse(it in text, text) }
        }
        val visible = "$session ${session.pinned()} ${session.pinned().tokens} ${server.configuration()}"
        listOf("access-1", "refresh-1", "clave-de-prueba").forEach { assertFalse(it in visible, visible) }
    }

    @Test
    fun onlyHttpsIsAccepted() {
        SupabaseHttp(SupabaseConfiguration("https://ejemplo.supabase.co", "clave-de-prueba"))
        listOf(
            "http://ejemplo.supabase.co",
            "http://localhost.example.com",
            "http://localhost@example.com",
            "ftp://localhost",
            "ejemplo.supabase.co",
        ).forEach { url ->
            assertFailsWith<IllegalArgumentException>(url) { SupabaseHttp(SupabaseConfiguration(url, "clave-de-prueba")) }
        }
    }
}
