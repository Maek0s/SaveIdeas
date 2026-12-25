package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.sync.SessionExpired
import com.maek0s.saveideas.application.sync.SyncBatch
import com.maek0s.saveideas.application.sync.SyncItem
import com.maek0s.saveideas.application.sync.SyncKey
import com.maek0s.saveideas.application.sync.SyncKind
import com.maek0s.saveideas.application.sync.UpdateRequired
import java.io.IOException
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer

/** Sent 64 bytes at a time, which is more than the request takes: MockWebServer slows that down too. */
private val DRIPPING = " ".repeat(6_400)

class SupabaseSyncTest {
    private val server = MockWebServer()
    private val vault = MemoryVault()
    private var now = 1_000_000L

    private val idea = SyncItem(SyncKey(SyncKind.Idea, "i1"), 4, buildJsonObject { put("title", "Canción \"😀\"\n") })
    private val project = SyncItem(SyncKey(SyncKind.Project, "p1"), 0, buildJsonObject { put("name", "App") })
    private val deleted = SyncItem(SyncKey(SyncKind.Category, "c1"), 2, null)

    @BeforeTest
    fun startServer() = server.start()

    @AfterTest
    fun stopServer() = server.shutdown()

    private suspend fun signedIn(): SupabaseSession {
        server.enqueue(sessionAnswer("1"))
        return SupabaseSession(server.http(), vault, FakeBrowser()) { now }.also { it.signIn() }.also { server.takeRequest() }
    }

    private fun sync(session: SupabaseSession, timeoutMillis: Long = 5_000) = SupabaseSync(server.http(timeoutMillis), session)

    private fun batch(vararg items: String, cursor: Long = 9) =
        MockResponse().setBody("""{"items":[${items.joinToString()}],"cursor":$cursor}""")

    private fun item(
        kind: String = "\"idea\"",
        id: String = "\"i1\"",
        version: String = "5",
        format: String = "1",
        deleted: String = "false",
        data: String = "{}",
    ) = """{"kind":$kind,"id":$id,"version":$version,"format":$format,"deleted":$deleted,"data":$data}"""

    private suspend fun takeRequest(): RecordedRequest = withContext(Dispatchers.IO) {
        checkNotNull(server.takeRequest(5, TimeUnit.SECONDS)) { "No request arrived." }
    }

    /** Enters with another account, whose tokens are access-other and refresh-other. */
    private suspend fun SupabaseSession.changeAccount() {
        signOut()
        takeRequest()
        signIn()
        assertEquals(OTHER_PERSON, user.value)
    }

    @Test
    fun exchangeSendsExactJson() = runBlocking<Unit> {
        val session = signedIn()
        server.enqueue(batch())

        sync(session).exchange(PERSON.id, listOf(project, idea, deleted), 7)

        val request = server.takeRequest()
        assertEquals("POST /rest/v1/rpc/sync_items HTTP/1.1", request.requestLine)
        assertEquals("clave-de-prueba", request.getHeader("apikey"))
        assertEquals("Bearer access-1", request.getHeader("Authorization"))
        assertEquals("application/json", request.getHeader("Content-Type"))
        assertEquals(
            """{"p_changes":[""" +
                """{"kind":"project","id":"p1","base":0,"format":1,"deleted":false,"data":{"name":"App"}},""" +
                """{"kind":"idea","id":"i1","base":4,"format":1,"deleted":false,"data":{"title":"Canción \"😀\"\n"}},""" +
                """{"kind":"category","id":"c1","base":2,"format":1,"deleted":true,"data":null}],"p_after":7}""",
            request.body.readUtf8(),
        )
    }

    @Test
    fun whatWasSentComesBackEqual() = runBlocking {
        val session = signedIn()
        server.enqueue(
            batch(
                item(kind = "\"category\"", id = "\"c1\"", version = "2", deleted = "true", data = "null"),
                item(version = "4", data = """{"title":"Canción \"😀\"\n"}"""),
                item(kind = "\"project\"", id = "\"p1\"", version = "8", data = """{"name":"App"}"""),
            ),
        )

        val answer = sync(session).exchange(PERSON.id, listOf(project, idea, deleted), 7)

        assertEquals(SyncBatch(listOf(deleted, idea, project.copy(version = 8)), 9), answer)
    }

    @Test
    fun answer401() = runBlocking {
        val session = signedIn()
        server.enqueue(status(401))
        server.enqueue(sessionAnswer("2"))
        server.enqueue(batch())

        assertEquals(SyncBatch(emptyList(), 9), sync(session).exchange(PERSON.id, listOf(idea), 7))

        val first = server.takeRequest()
        assertEquals("/auth/v1/token?grant_type=refresh_token", server.takeRequest().path)
        val second = server.takeRequest()
        assertEquals("Bearer access-2", second.getHeader("Authorization"))
        assertEquals(first.body.readUtf8(), second.body.readUtf8())

        server.enqueue(status(401))
        server.enqueue(sessionAnswer("3"))
        server.enqueue(status(401))
        assertFailsWith<SessionExpired> { sync(session).exchange(PERSON.id, listOf(idea), 7) }
        assertEquals(7, server.requestCount)

        server.enqueue(status(401))
        server.enqueue(status(400))
        assertFailsWith<SessionExpired> { sync(session).exchange(PERSON.id, listOf(idea), 7) }
        assertEquals(9, server.requestCount)
        assertEquals(PERSON, session.user.value)
    }

    @Test
    fun newerFormat() = runBlocking {
        val sync = sync(signedIn())
        listOf(
            batch(item(format = "2")),
            batch(item(format = "2", data = "7")),
            batch(item(), item(id = "\"i2\"", format = "3")),
            batch(item(version = "null"), item(format = "2")),
            batch(item(kind = "\"tag\"")),
        ).forEach {
            server.enqueue(it)
            assertFailsWith<UpdateRequired> { sync.exchange(PERSON.id, emptyList(), 0) }
        }
    }

    @Test
    fun anIncoherentAnswerIsAnError() = runBlocking {
        val sync = sync(signedIn())
        val answers = listOf(
            "",
            "no es JSON",
            "null",
            "[]",
            "{}",
            "[".repeat(60_000),
            """{"items":[]}""",
            """{"cursor":9}""",
            """{"items":{},"cursor":9}""",
            """{"items":[],"cursor":"9"}""",
            """{"items":[],"cursor":9.5}""",
            """{"items":[],"cursor":2}""",
            """{"items":[${item()},"cursor":9}""",
            """{"items":[7],"cursor":9}""",
        ) + listOf(
            item(kind = "7"),
            item(kind = "null"),
            item(id = "\"\""),
            item(id = "7"),
            item(version = "\"5\""),
            item(version = "0"),
            item(version = "10"),
            item(version = "3"),
            item(format = "0"),
            item(format = "null"),
            item(format = "\"1\""),
            item(deleted = "\"false\""),
            item(deleted = "null"),
            item(deleted = "true"),
            item(data = "null"),
            item(data = "[]"),
            """{"kind":"idea","id":"i1","version":5,"format":1,"deleted":true}""",
            "${item()},${item(version = "6")}",
            "${item()},${item(id = "\"i2\"")}",
        ).map { """{"items":[$it],"cursor":9}""" }
        answers.forEach { answer ->
            server.enqueue(MockResponse().setBody(answer))
            assertFailsWith<IOException>(answer.take(120)) { sync.exchange(PERSON.id, listOf(project), 3) }
        }
    }

    @Test
    fun anyOtherStatusIsAnError() = runBlocking {
        val sync = sync(signedIn())
        listOf(204, 400, 403, 404, 429, 500, 503).forEach { code ->
            val before = server.requestCount
            server.enqueue(if (code == 204) MockResponse().setResponseCode(204) else batch().setResponseCode(code))
            assertFailsWith<IOException>("status $code") { sync.exchange(PERSON.id, listOf(idea), 0) }
            assertEquals(before + 1, server.requestCount)
        }
    }

    @Test
    fun answerOver32MiB() = runBlocking<Unit> {
        val sync = sync(signedIn())
        fun answerOf(size: Int) = """{"items":[],"cursor":9}""".let { it + " ".repeat(size - it.length) }
        val limit = 32 * 1_048_576
        server.enqueue(MockResponse().setBody(Buffer().writeUtf8(answerOf(limit))))
        assertEquals(9, sync.exchange(PERSON.id, emptyList(), 0).cursor)

        server.enqueue(MockResponse().setBody(Buffer().writeUtf8(answerOf(limit + 1))))
        assertFailsWith<IOException> { sync.exchange(PERSON.id, emptyList(), 0) }
    }

    @Test
    fun redirectsAreNotFollowed() = runBlocking {
        val sync = sync(signedIn())
        listOf(301, 302, 303, 307, 308).forEach { code ->
            val before = server.requestCount
            server.enqueue(MockResponse().setResponseCode(code).addHeader("Location", server.url("/other")))
            assertFailsWith<IOException>("status $code") { sync.exchange(PERSON.id, listOf(idea), 0) }
            assertEquals(before + 1, server.requestCount)
        }
    }

    @Test
    fun aCutConnectionIsNotRepeated() = runBlocking {
        val sync = sync(signedIn())
        listOf(SocketPolicy.DISCONNECT_AFTER_REQUEST, SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY).forEach { policy ->
            val before = server.requestCount
            server.enqueue(batch(item()).setSocketPolicy(policy))
            assertFailsWith<IOException>("$policy") { sync.exchange(PERSON.id, listOf(idea), 0) }
            assertEquals(before + 1, server.requestCount)
        }
    }

    // Accounts

    @Test
    fun nothingIsSentWithAnotherAccount() = runBlocking {
        val session = signedIn()

        assertFailsWith<IOException> { sync(session).exchange(OTHER_PERSON.id, listOf(idea), 0) }

        assertEquals(1, server.requestCount)
    }

    @Test
    fun accountChangedDuringTheRequest() = runBlocking {
        val session = signedIn()
        server.enqueue(batch().setHeadersDelay(400, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(sessionAnswer("other", OTHER_PERSON))
        val exchange = async(Dispatchers.Default) { runCatching { sync(session).exchange(PERSON.id, listOf(idea), 0) } }
        takeRequest()

        session.changeAccount()

        assertTrue(exchange.await().exceptionOrNull() is IOException)
    }

    @Test
    fun renewingNeverTakesTheTokenOfAnotherAccount() = runBlocking {
        val session = signedIn()
        // The other account enters while this request waits for its 401.
        server.enqueue(status(401).setHeadersDelay(400, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(sessionAnswer("other", OTHER_PERSON))
        val exchange = async(Dispatchers.Default) { runCatching { sync(session).exchange(PERSON.id, listOf(idea), 0) } }
        takeRequest()
        session.changeAccount()
        assertTrue(exchange.await().exceptionOrNull() is IOException)

        // And now while the token is being renewed.
        now += HOUR
        server.enqueue(sessionAnswer("late", OTHER_PERSON).setHeadersDelay(400, TimeUnit.MILLISECONDS))
        server.enqueue(MockResponse().setResponseCode(204))
        server.enqueue(sessionAnswer("1"))
        takeRequest()
        val renewing = async(Dispatchers.Default) { runCatching { sync(session).exchange(OTHER_PERSON.id, listOf(idea), 0) } }
        takeRequest()
        session.signOut()
        val logout = takeRequest()
        session.signIn()
        assertTrue(renewing.await().exceptionOrNull() is IOException)

        val paths = listOf(logout, takeRequest()).map { it.path }
        assertEquals(listOf("/auth/v1/logout?scope=local", "/auth/v1/token?grant_type=pkce"), paths)
        assertEquals(PERSON, session.user.value)
        assertEquals("access-1", session.accessToken())
    }

    // Time

    @Test
    fun aSlowAnswerIsAbandoned() = runBlocking {
        val session = signedIn()
        listOf(
            batch().setSocketPolicy(SocketPolicy.NO_RESPONSE),
            // Every read gets something, so no read alone takes too long.
            batch().setBody(DRIPPING).throttleBody(64, 40, TimeUnit.MILLISECONDS),
        ).forEach { answer ->
            server.enqueue(answer)
            val startedAt = System.nanoTime()
            assertFailsWith<IOException> { sync(session, timeoutMillis = 200).exchange(PERSON.id, emptyList(), 0) }
            assertTrue(System.nanoTime() - startedAt < 2_000_000_000)
        }
    }

    @Test
    fun cancellingClosesTheConnection() = runBlocking {
        val session = signedIn()
        ServerSocket(0, 1, InetAddress.getByName("localhost")).use { stuck ->
            val http = SupabaseHttp(SupabaseConfiguration("http://localhost:${stuck.localPort}", "clave-de-prueba"))
            val exchange = launch(Dispatchers.Default) { SupabaseSync(http, session).exchange(PERSON.id, emptyList(), 0) }
            withContext(Dispatchers.IO) { stuck.accept() }.use { connection ->
                connection.soTimeout = 5_000
                val input = connection.getInputStream()
                withContext(Dispatchers.IO) { input.read() }

                withTimeout(2_000) { exchange.cancelAndJoin() }

                // The rest of the request and then the end; a connection left open would time out instead.
                withContext(Dispatchers.IO) {
                    try {
                        while (input.read() >= 0) Unit
                    } catch (error: SocketException) {
                        assertTrue("reset" in error.message.orEmpty().lowercase(), error.message)
                    }
                }
            }
        }
    }

    @Test
    fun cancellingDoesNotWaitForTheRestOfTheAnswer() = runBlocking {
        val session = signedIn()
        server.enqueue(batch().setBody(DRIPPING).throttleBody(64, 1, TimeUnit.SECONDS))
        val exchange = launch(Dispatchers.Default) { sync(session).exchange(PERSON.id, emptyList(), 0) }
        takeRequest()
        delay(100)

        withTimeout(500) { exchange.cancelAndJoin() }
    }
}
