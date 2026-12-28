package com.maek0s.saveideas.github

import com.maek0s.saveideas.application.Proposal
import com.maek0s.saveideas.application.ProposalKeyRejected
import com.maek0s.saveideas.application.ProposalSource
import com.maek0s.saveideas.application.proposalNotes
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.infrastructure.readLimited
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private val REPOSITORY_NAME = Regex("""^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$""")
private val ADDRESS = Regex("""^https://github\.com/\S+$""")
private val IDEA_MARK = Regex("""^\[idea:([0-9A-Fa-f]{8}(?:-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12})\]$""")

/** Whoever creates a repository for an idea ends its description with the mark. */
private val REPOSITORY_MARK = Regex("""\[idea:([0-9A-Fa-f]{8}(?:-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12})\]\s*$""")

/** GitHub dates the push of an empty repository up to a second after creating it. */
private const val EMPTY_MARGIN = 1_000L

private const val FIRST_VERSION_CHECK = "Abrir la primera versión y comprobar que hace lo que pedías. El README explica cómo abrirla."

/** Accepting a proposal pushes to its repository in the same second; the hour allows for clocks that differ. */
private const val PUSH_MARGIN = 3_600_000L

/** A hundred proposals take about 1.6 MB. */
private const val ANSWER_LIMIT = 10_485_760L

/** Reads the change proposals of the user's own repositories, and those created for an idea; it only sends GET requests. */
internal class GitHubProposals(
    /** Only tests use another one. */
    private val server: String = "https://api.github.com",
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 30_000,
    /** For the whole question: the other limits start again with every request and every read. */
    private val totalTimeoutMillis: Long = 120_000,
    private val key: suspend () -> String?,
) : ProposalSource {
    override suspend fun proposals(since: Long): List<Proposal>? = withContext(Dispatchers.IO) {
        val deadline = Deadline(totalTimeoutMillis)
        val key = key() ?: return@withContext null
        val repositories = list("/user/repos?affiliation=owner&sort=pushed&direction=desc&per_page=100", key, deadline)
            ?: throw IOException("GitHub did not list the repositories")
        val recent = expected { pushedSince(repositories, since - PUSH_MARGIN) }
        val firstVersions = expected { recent.mapNotNull(::firstVersion) }
        val names = expected { recent.map { requireNotNull(it.text("full_name")?.takeIf(REPOSITORY_NAME::matches)) } }
        firstVersions + names.flatMap { name ->
            // A missing list means that the repository was deleted or has its proposals turned off.
            val pulls = list("/repos/$name/pulls?state=all&sort=updated&direction=desc&per_page=100", key, deadline).orEmpty()
            expected { pulls.flatMap(::markedProposals) }
        }
    }

    private fun pushedSince(repositories: List<JsonObject>, since: Long): List<JsonObject> = repositories
        .filter { repository -> repository.text("pushed_at")?.let(::millis)?.let { it >= since } == true }

    /**
     * A new project gets its first version without a proposal: its repository counts as an accepted one, which the
     * user always has to try. Null when it was not created for an idea or has no code yet.
     */
    private fun firstVersion(repository: JsonObject): Proposal? {
        val ideaId = REPOSITORY_MARK.find(repository.text("description").orEmpty())?.groupValues?.get(1) ?: return null
        val createdAt = millis(requireNotNull(repository.text("created_at")))
        val pushedAt = millis(requireNotNull(repository.text("pushed_at")))
        if (pushedAt - createdAt <= EMPTY_MARGIN) return null
        return Proposal(
            ideaId = ideaId.lowercase(),
            url = requireNotNull(repository.text("html_url")?.takeIf(ADDRESS::matches)),
            open = false,
            // Not the push, which moves with every later change.
            mergedAt = createdAt,
            checks = listOf(ManualCheck(FIRST_VERSION_CHECK)),
        )
    }

    /** One for each idea that the description names on a line of its own. */
    private fun markedProposals(pull: JsonObject): List<Proposal> {
        val description = pull.text("body").orEmpty()
        val ideaIds = description.lineSequence()
            .mapNotNull { line -> IDEA_MARK.matchEntire(line.trim())?.groupValues?.get(1)?.lowercase() }
            .distinct().toList()
        if (ideaIds.isEmpty()) return emptyList()
        val notes = proposalNotes(description)
        return ideaIds.map { ideaId ->
            Proposal(
                ideaId = ideaId,
                url = requireNotNull(pull.text("html_url")?.takeIf(ADDRESS::matches)),
                open = requireNotNull(pull.text("state")) == "open",
                mergedAt = pull.text("merged_at")?.let(::millis),
                updatedAt = millis(requireNotNull(pull.text("updated_at"))),
                attention = notes.attention,
                checks = notes.checks,
                answer = notes.answer,
            )
        }
    }

    /** Null when GitHub does not find [path]. */
    private fun list(path: String, key: String, deadline: Deadline): List<JsonObject>? {
        deadline.check()
        val connection = (URL(server + path).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            // The key must not reach another server.
            instanceFollowRedirects = false
            setRequestProperty("Authorization", "Bearer $key")
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
            setRequestProperty("User-Agent", "SaveIdeas")
        }
        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (status == HttpURLConnection.HTTP_UNAUTHORIZED) throw ProposalKeyRejected()
            if (status == HttpURLConnection.HTTP_FORBIDDEN && !connection.reachedLimit(deadline)) throw ProposalKeyRejected()
            if (status != HttpURLConnection.HTTP_OK) throw IOException("GitHub answered with status $status")
            val answer = connection.inputStream.use { it.read(deadline) }
            return expected { (Json.parseToJsonElement(answer) as JsonArray).map { it as JsonObject } }
        } finally {
            connection.disconnect()
        }
    }

    /** Whether a 403 is a limit of use; otherwise the key lacks a permission. */
    private fun HttpURLConnection.reachedLimit(deadline: Deadline): Boolean =
        getHeaderField("X-RateLimit-Remaining") == "0" ||
            getHeaderField("Retry-After") != null ||
            errorStream?.use { it.read(deadline) }.orEmpty().contains("rate limit", ignoreCase = true)

    private fun InputStream.read(deadline: Deadline): String =
        readLimited(ANSWER_LIMIT, deadline::check) ?: throw IOException("GitHub sent too long an answer")

    /** Turns any surprise in the content of an answer into one error that does not quote it. */
    private fun <T> expected(read: () -> T): T = try {
        read()
    } catch (_: RuntimeException) {
        throw IOException("GitHub sent an unexpected answer")
    } catch (_: StackOverflowError) {
        // The parser recurses on every nested array.
        throw IOException("GitHub sent an unexpected answer")
    }

    /** Null only for a JSON null: a missing field or another type is an unexpected answer. */
    private fun JsonObject.text(name: String): String? {
        val value = getValue(name)
        if (value is JsonNull) return null
        return (value as JsonPrimitive).also { require(it.isString) }.content
    }

    private fun millis(date: String): Long = Instant.parse(date).toEpochMilliseconds()

    /** Checked by hand between blocking calls, which a coroutine timeout cannot interrupt. */
    private class Deadline(private val limitMillis: Long) {
        private val startedAt = System.nanoTime()

        fun check() {
            if (System.nanoTime() - startedAt >= limitMillis * 1_000_000) throw IOException("GitHub took too long")
        }
    }
}
