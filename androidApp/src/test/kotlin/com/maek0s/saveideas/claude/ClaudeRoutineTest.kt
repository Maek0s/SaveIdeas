package com.maek0s.saveideas.claude

import com.maek0s.saveideas.application.IdeaForConnector
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.application.SendRejected
import com.maek0s.saveideas.application.asText
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy

class ClaudeRoutineTest {
    private val server = MockWebServer()
    private val idea = IdeaForConnector(
        id = "idea-1",
        title = "Una \"idea\" con acentos: canción, pingüino",
        details = "Primera línea\nSegunda \\ línea 😀",
        categoryNames = listOf("App"),
    )

    @BeforeTest
    fun startServer() = server.start()

    @AfterTest
    fun stopServer() = server.shutdown()

    private fun routine(
        address: String = server.url("/fire").toString(),
        readTimeoutMillis: Int = 5_000,
    ) = ClaudeRoutine(connectTimeoutMillis = 5_000, readTimeoutMillis = readTimeoutMillis) {
        ClaudeCredentials(address, "clave-de-prueba")
    }

    private fun failureOf(routine: ClaudeRoutine = routine()): SendFailure =
        assertFailsWith<SendRejected> { runBlocking { routine.send(idea) } }.failure

    private fun conversation(url: String) = MockResponse().setBody("""{"claude_code_session_url":"$url"}""")

    @Test
    fun sendsTheIdeaAndReturnsTheConversation() {
        server.enqueue(
            MockResponse().setBody(
                """{"type":"routine_fire","claude_code_session_id":"session_1","claude_code_session_url":"https://claude.ai/code/session_1"}""",
            ),
        )

        val url = runBlocking { routine().send(idea) }

        assertEquals("https://claude.ai/code/session_1", url)
        val request = server.takeRequest()
        assertEquals("POST /fire HTTP/1.1", request.requestLine)
        assertEquals("Bearer clave-de-prueba", request.getHeader("Authorization"))
        assertEquals("2023-06-01", request.getHeader("anthropic-version"))
        assertEquals("experimental-cc-routine-2026-04-01", request.getHeader("anthropic-beta"))
        assertEquals("application/json", request.getHeader("Content-Type"))
        val body = Json.parseToJsonElement(request.body.readUtf8()).jsonObject
        assertEquals(idea.asText(), body.getValue("text").jsonPrimitive.content)
    }

    @Test
    fun translatesEveryErrorStatus() {
        val expected = mapOf(
            400 to SendFailure.Rejected,
            401 to SendFailure.Unrecognized,
            404 to SendFailure.Unrecognized,
            403 to SendFailure.Forbidden,
            429 to SendFailure.LimitReached,
            500 to SendFailure.Unavailable,
            503 to SendFailure.Unavailable,
            302 to SendFailure.Unknown,
            502 to SendFailure.Unknown,
            504 to SendFailure.Unknown,
        )
        expected.forEach { (status, failure) ->
            val before = server.requestCount
            server.enqueue(MockResponse().setResponseCode(status).setBody("{}"))

            assertEquals(failure, failureOf(), "status $status")
            assertEquals(before + 1, server.requestCount, "status $status")
        }
    }

    @Test
    fun doesNotFollowRedirects() {
        server.enqueue(MockResponse().setResponseCode(302).addHeader("Location", server.url("/other")))
        server.enqueue(conversation("https://claude.ai/code/session_1"))

        assertEquals(SendFailure.Unknown, failureOf())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun reportsNoConnectionWhenTheServerCannotBeReached() {
        val address = server.url("/fire").toString()
        server.shutdown()

        assertEquals(SendFailure.Offline, failureOf(routine(address)))
    }

    @Test
    fun neverRepeatsARequestThatWasCutOff() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
        server.enqueue(conversation("https://claude.ai/code/session_1"))
        server.enqueue(conversation("https://claude.ai/code/session_2"))

        assertEquals(SendFailure.Unknown, failureOf())
        assertEquals(1, server.requestCount)
    }

    @Test
    fun reportsAnUncertainResultWhenTheAnswerIsLate() {
        server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))

        assertEquals(SendFailure.Unknown, failureOf(routine(readTimeoutMillis = 300)))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun reportsAnUncertainResultWhenTheAnswerIsCutShort() {
        server.enqueue(
            conversation("https://claude.ai/code/session_1")
                .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY),
        )

        assertEquals(SendFailure.Unknown, failureOf())
    }

    @Test
    fun doesNotTrustAnUnexpectedAnswer() {
        val answers = listOf(
            "no es JSON",
            "",
            "{}",
            "[]",
            "null",
            """{"claude_code_session_url":null}""",
            """{"claude_code_session_url":7}""",
            """{"claude_code_session_url":{"href":"https://claude.ai/x"}}""",
            """{"claude_code_session_url":"http://claude.ai/x"}""",
            """{"claude_code_session_url":"https://claude.ai.example.com/x"}""",
            """{"claude_code_session_url":"https://claude.ai/x y"}""",
            """{"claude_code_session_url":"https://claude.ai/x","padding":"${"x".repeat(70_000)}"}""",
            "[".repeat(60_000),
        )
        answers.forEach { answer ->
            server.enqueue(MockResponse().setBody(answer))

            assertEquals(SendFailure.Unknown, failureOf(), answer.take(80))
        }
    }

    @Test
    fun asksToReviewTheConnectionWithoutCredentials() {
        assertEquals(SendFailure.Unrecognized, failureOf(ClaudeRoutine { null }))
        assertEquals(0, server.requestCount)
    }
}
