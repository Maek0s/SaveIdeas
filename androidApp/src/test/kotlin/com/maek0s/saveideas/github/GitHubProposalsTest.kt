package com.maek0s.saveideas.github

import com.maek0s.saveideas.application.Proposal
import com.maek0s.saveideas.application.ProposalKeyRejected
import com.maek0s.saveideas.domain.ManualCheck
import java.util.concurrent.TimeUnit
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okhttp3.mockwebserver.SocketPolicy

private const val KEY = "github_pat_prueba"
private const val IDEA = "0a1b2c3d-1111-4222-8333-444455556666"
private const val OTHER_IDEA = "0a1b2c3d-1111-4222-8333-444455557777"
private const val URL = "https://github.com/usuario/proyecto/pull/1"
private const val REPOSITORIES = "/user/repos?affiliation=owner&sort=pushed&direction=desc&per_page=100"
private const val RECENT = "2026-12-25T10:00:00Z"
private const val MEGABYTE = 1_048_576

class GitHubProposalsTest {
    private val server = MockWebServer()
    private val answers = mutableMapOf<String, MockResponse>()
    private val since = millis(RECENT)

    @BeforeTest
    fun startServer() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = answers[request.path] ?: status(599)
        }
        server.start()
    }

    @AfterTest
    fun stopServer() = server.shutdown()

    private fun millis(date: String) = Instant.parse(date).toEpochMilliseconds()

    private fun status(code: Int) = MockResponse().setResponseCode(code).setBody("{}")

    private fun json(body: String) = MockResponse().setBody(body)

    private fun pulls(repository: String) = "/repos/$repository/pulls?state=all&sort=updated&direction=desc&per_page=100"

    private fun repository(
        name: String,
        pushedAt: String? = RECENT,
        description: String? = null,
        createdAt: String = "2026-12-01T10:00:00Z",
    ) = """{"full_name":"$name","html_url":"https://github.com/$name","description":${JsonPrimitive(description)},""" +
        """"created_at":"$createdAt","pushed_at":${pushedAt?.let { "\"$it\"" }},"private":true}"""

    private fun pull(body: String?, state: String = "open", mergedAt: String? = null, url: String = URL) =
        """{"html_url":"$url","state":"$state","draft":false,"updated_at":"$RECENT","merged_at":${mergedAt?.let { "\"$it\"" }},"body":${JsonPrimitive(body)}}"""

    private fun answerRepositories(vararg names: String) {
        answers[REPOSITORIES] = json(names.joinToString(",", "[", "]") { repository(it) })
    }

    private fun answerPulls(vararg pulls: String) {
        answerRepositories("usuario/proyecto")
        answers[pulls("usuario/proyecto")] = json(pulls.joinToString(",", "[", "]"))
    }

    private fun source(readTimeoutMillis: Int = 5_000, totalTimeoutMillis: Long = 30_000) = GitHubProposals(
        server.url("/").toString().removeSuffix("/"),
        readTimeoutMillis = readTimeoutMillis,
        totalTimeoutMillis = totalTimeoutMillis,
    ) { KEY }

    private fun read(source: GitHubProposals = source()): List<Proposal>? = runBlocking { source.proposals(since) }

    /** Any failure except a rejected key, and never with the key in its text. */
    private fun assertFails(message: String? = null, source: GitHubProposals = source()) {
        val error = assertFailsWith<Exception>(message) { read(source) }
        assertFalse(error is ProposalKeyRejected, message)
        assertFalse(error.stackTraceToString().contains(KEY), message)
    }

    private fun requestedPaths() = List(server.requestCount) { server.takeRequest().requestLine }

    @Test
    fun asksOnlyForRecentRepositories() {
        answers[REPOSITORIES] = json(
            listOf(
                repository("usuario/sin-cambios", pushedAt = null),
                repository("usuario/proyecto", pushedAt = "2026-12-25T09:00:00Z"),
                repository("usuario/antiguo", pushedAt = "2026-12-25T08:59:59Z"),
            ).joinToString(",", "[", "]"),
        )
        answers[pulls("usuario/proyecto")] = json("[]")

        assertEquals(emptyList(), read())

        assertEquals(listOf("GET $REPOSITORIES HTTP/1.1", "GET ${pulls("usuario/proyecto")} HTTP/1.1"), requestedPaths())
    }

    @Test
    fun sendsTheKeyAndTheExpectedHeaders() {
        answerPulls()

        read()

        assertEquals(2, server.requestCount)
        repeat(2) {
            val request = server.takeRequest()
            assertEquals("Bearer $KEY", request.getHeader("Authorization"))
            assertEquals("application/vnd.github+json", request.getHeader("Accept"))
            assertEquals("2022-11-28", request.getHeader("X-GitHub-Api-Version"))
            assertEquals("SaveIdeas", request.getHeader("User-Agent"))
        }
    }

    @Test
    fun readsTheMarkOnItsOwnLine() {
        val mark = "[idea:$IDEA]"
        val expected = mapOf(
            mark to listOf(IDEA),
            "Resumen\r\n\r\n$mark\r\nFin" to listOf(IDEA),
            "Resumen\n \t$mark  \n" to listOf(IDEA),
            "[idea:${IDEA.uppercase()}]" to listOf(IDEA),
            "$mark\n[idea:$OTHER_IDEA]\n[idea:${IDEA.uppercase()}]" to listOf(IDEA, OTHER_IDEA),
            "Resuelve $mark" to emptyList(),
            "$mark hecho" to emptyList(),
            "$mark $mark" to emptyList(),
            "> $mark" to emptyList(),
            "[idea:${IDEA.dropLast(1)}]" to emptyList(),
            "[idea:${IDEA}0]" to emptyList(),
            "[idea:${IDEA.replace('-', '0')}]" to emptyList(),
            "[idea:]" to emptyList(),
            "" to emptyList(),
            null to emptyList(),
        )

        expected.forEach { (body, ideas) ->
            answerPulls(pull(body))

            assertEquals(ideas.map { Proposal(it, URL, open = true, mergedAt = null, updatedAt = since) }, read(), "$body")
        }
    }

    @Test
    fun readsStateAndMergeDate() {
        val mark = "[idea:$IDEA]"
        answerPulls(
            pull(mark),
            pull(mark, state = "closed", mergedAt = "2026-12-25T10:30:05Z"),
            pull(mark, state = "closed"),
        )

        assertEquals(
            listOf(
                Proposal(IDEA, URL, open = true, mergedAt = null, updatedAt = since),
                Proposal(IDEA, URL, open = false, mergedAt = millis("2026-12-25T10:30:05Z"), updatedAt = since),
                Proposal(IDEA, URL, open = false, mergedAt = null, updatedAt = since),
            ),
            read(),
        )
    }

    @Test
    fun readsWhatTheUserHasToDo() {
        answerPulls(pull("## Probar a mano\n- [ ] Abrir\n\n## Necesita al propietario\nFalta algo\n\n[idea:$IDEA]"))

        val proposal = read()?.single()

        assertEquals("Falta algo", proposal?.attention)
        assertEquals(listOf(ManualCheck("Abrir")), proposal?.checks)
    }

    @Test
    fun joinsTheProposalsOfEveryRepository() {
        answerRepositories("usuario/proyecto", "usuario/otro.proyecto_2")
        answers[pulls("usuario/proyecto")] = json("[${pull("[idea:$IDEA]")}]")
        answers[pulls("usuario/otro.proyecto_2")] = json("[${pull("[idea:$OTHER_IDEA]")}]")

        assertEquals(listOf(IDEA, OTHER_IDEA), read()?.map(Proposal::ideaId))
    }

    private fun readRepository(description: String?, createdAt: String, pushedAt: String): List<Proposal>? {
        answers[REPOSITORIES] = json("[${repository("usuario/nuevo", pushedAt, description, createdAt)}]")
        answers[pulls("usuario/nuevo")] = json("[]")
        return read()
    }

    @Test
    fun readsANewProjectAsAcceptedWithSomethingToTry() {
        val proposal = readRepository("Convierte grados [idea:$IDEA]", "2026-12-25T10:10:00Z", "2026-12-25T10:10:05Z")?.single()

        assertEquals(IDEA, proposal?.ideaId)
        assertEquals("https://github.com/usuario/nuevo", proposal?.url)
        assertEquals(false, proposal?.open)
        assertEquals(millis("2026-12-25T10:10:00Z"), proposal?.mergedAt)
        assertEquals(listOf(false), proposal?.checks?.map(ManualCheck::done))
    }

    @Test
    fun laterPushesDoNotMoveTheDateOfANewProject() {
        val proposal = readRepository("[idea:$IDEA]", "2026-12-25T10:10:00Z", "2026-12-27T08:00:00Z")?.single()

        assertEquals(millis("2026-12-25T10:10:00Z"), proposal?.mergedAt)
    }

    @Test
    fun ignoresRepositoriesThatAreNotAPublishedIdea() {
        val created = "2026-12-25T10:10:00Z"
        val pushed = "2026-12-25T10:10:05Z"

        assertEquals(emptyList(), readRepository("[idea:$IDEA]", created, created), "still empty")
        assertEquals(emptyList(), readRepository("[idea:$IDEA]", created, "2026-12-25T10:10:01Z"), "still empty")
        assertEquals(emptyList(), readRepository("[idea:$IDEA] de otro", created, pushed), "not at the end")
        assertEquals(emptyList(), readRepository("Algo", created, pushed), "no mark")
        assertEquals(emptyList(), readRepository(null, created, pushed), "no description")
    }

    @Test
    fun rejectsAnInvalidKey() {
        listOf(401, 403).forEach { code ->
            answers[REPOSITORIES] = status(code)
            assertFailsWith<ProposalKeyRejected>("status $code") { read() }

            answerRepositories("usuario/proyecto")
            answers[pulls("usuario/proyecto")] = status(code)
            assertFailsWith<ProposalKeyRejected>("status $code on a repository") { read() }
        }
        answers[REPOSITORIES] = status(403).setHeader("X-RateLimit-Remaining", "4999")
            .setBody("""{"message":"Resource not accessible by personal access token"}""")
        assertFailsWith<ProposalKeyRejected> { read() }
    }

    @Test
    fun doesNotBlameTheKeyForLimits() {
        val limits = listOf(
            status(429),
            status(403).setHeader("X-RateLimit-Remaining", "0"),
            status(403).setHeader("Retry-After", "60"),
            status(403).setBody("""{"message":"You have exceeded a secondary Rate Limit."}"""),
        )
        limits.forEachIndexed { index, limit ->
            answers[REPOSITORIES] = limit

            assertFails("limit $index")
        }
    }

    @Test
    fun failsWhenOneRepositoryFails() {
        answerRepositories("usuario/proyecto", "usuario/averiado", "usuario/posterior")
        answers[pulls("usuario/proyecto")] = json("[${pull("[idea:$IDEA]")}]")
        answers[pulls("usuario/averiado")] = status(500)
        answers[pulls("usuario/posterior")] = json("[]")

        assertFails()

        assertEquals(3, server.requestCount)
    }

    @Test
    fun treatsAMissingRepositoryAsEmpty() {
        answerRepositories("usuario/borrado", "usuario/proyecto")
        answers[pulls("usuario/borrado")] = status(404)
        answers[pulls("usuario/proyecto")] = json("[${pull("[idea:$IDEA]")}]")

        assertEquals(listOf(Proposal(IDEA, URL, open = true, mergedAt = null, updatedAt = since)), read())

        answers[REPOSITORIES] = status(404)
        assertFails("the list of repositories is never missing")
    }

    @Test
    fun doesNotFollowRedirects() {
        MockWebServer().use { destination ->
            destination.start()
            destination.enqueue(json("[]"))
            answers[REPOSITORIES] = status(301).setHeader("Location", destination.url("/"))

            assertFails()

            assertEquals(1, server.requestCount)
            assertEquals(0, destination.requestCount)
        }
    }

    @Test
    fun failsOnAnUnexpectedAnswer() {
        val mark = "[idea:$IDEA]"
        val repositories = listOf(
            "no es JSON",
            "",
            "{}",
            "null",
            "[7]",
            "[{}]",
            "[".repeat(60_000),
            "[${" ".repeat(10 * MEGABYTE)}]",
            "[${repository("usuario/proyecto", pushedAt = "ayer")}]",
            "[${repository("usuario")}]",
            "[${repository("usuario/proyecto/pulls?x=")}]",
            """[{"full_name":7,"pushed_at":"$RECENT"}]""",
        )
        repositories.forEach { answer ->
            answers[REPOSITORIES] = json(answer)

            assertFails(answer.take(80))
        }
        assertEquals(repositories.size, server.requestCount)

        val pulls = listOf(
            "{}",
            "[{}]",
            "[${pull(mark, url = "http://github.com/usuario/proyecto/pull/1")}]",
            "[${pull(mark, url = "https://github.com.example.com/usuario/proyecto/pull/1")}]",
            "[${pull(mark, url = "https://github.com/usuario/proyecto/pull/1 2")}]",
            "[${pull(mark, mergedAt = "ayer")}]",
            """[{"html_url":"$URL","updated_at":"$RECENT","merged_at":null,"body":"$mark"}]""",
        )
        answerRepositories("usuario/proyecto")
        pulls.forEach { answer ->
            answers[pulls("usuario/proyecto")] = json(answer)

            assertFails(answer)
        }
    }

    @Test
    fun failsWhenTheAnswerIsCutShort() {
        answers[REPOSITORIES] = json("[${repository("usuario/proyecto")}]")
            .setSocketPolicy(SocketPolicy.DISCONNECT_DURING_RESPONSE_BODY)

        assertFails()
    }

    @Test
    fun failsWhenTheAnswerIsLate() {
        answers[REPOSITORIES] = MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE)

        assertFails(source = source(readTimeoutMillis = 300))
    }

    @Test
    fun failsWhenAnAnswerArrivesTooSlowly() {
        val slowBody = "[${" ".repeat(1_000)}]"
        listOf(200, 403).forEach { code ->
            answers[REPOSITORIES] = status(code).setBody(slowBody).throttleBody(100, 100, TimeUnit.MILLISECONDS)

            assertFails("status $code", source(totalTimeoutMillis = 300))
        }
    }

    @Test
    fun stopsAskingWhenTheTotalTimeIsOver() {
        val names = List(10) { "usuario/borrado-$it" }
        answerRepositories(*names.toTypedArray())
        names.forEach { answers[pulls(it)] = status(404).setHeadersDelay(100, TimeUnit.MILLISECONDS) }

        assertFails(source = source(totalTimeoutMillis = 300))

        assertTrue(server.requestCount < 1 + names.size)
    }

    @Test
    fun failsWithoutConnection() {
        val source = source()
        server.shutdown()

        assertFails(source = source)
    }

    @Test
    fun doesNothingWithoutAKey() {
        val source = GitHubProposals(server.url("/").toString().removeSuffix("/")) { null }

        assertNull(read(source))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun reportsAStoredKeyThatCannotBeRead() {
        val source = GitHubProposals(server.url("/").toString().removeSuffix("/")) { throw ProposalKeyRejected() }

        assertIs<ProposalKeyRejected>(assertFailsWith<Exception> { read(source) })
        assertEquals(0, server.requestCount)
    }
}
