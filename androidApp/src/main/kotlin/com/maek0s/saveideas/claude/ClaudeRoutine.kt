package com.maek0s.saveideas.claude

import com.maek0s.saveideas.application.IdeaConnector
import com.maek0s.saveideas.application.IdeaForConnector
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.application.SendRejected
import com.maek0s.saveideas.application.asText
import java.io.IOException
import java.io.InputStream
import java.net.HttpRetryException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.Buffer

private val CONVERSATION_ADDRESS = Regex("""^https://claude\.ai/\S+$""")

/** A real answer is a few hundred bytes. */
private const val ANSWER_LIMIT = 65_536L

/** Only https://claude.ai/ pages may be saved or opened. */
internal fun isConversation(url: String): Boolean = CONVERSATION_ADDRESS.matches(url)

/** Hands an idea to the Claude routine with a single request. */
internal class ClaudeRoutine(
    private val connectTimeoutMillis: Int = 15_000,
    private val readTimeoutMillis: Int = 60_000,
    private val credentials: suspend () -> ClaudeCredentials?,
) : IdeaConnector {
    override suspend fun send(idea: IdeaForConnector): String = withContext(Dispatchers.IO) {
        val target = credentials() ?: throw SendRejected(SendFailure.Unrecognized)
        val body = buildJsonObject { put("text", idea.asText()) }.toString().encodeToByteArray()
        val connection = prepare(target, body.size)
        try {
            try {
                connection.connect()
            } catch (error: IOException) {
                // Nothing has been sent yet.
                throw SendRejected(SendFailure.Offline)
            }
            try {
                deliver(connection, body)
            } catch (error: IOException) {
                throw SendRejected(SendFailure.Unknown)
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun prepare(target: ClaudeCredentials, bodySize: Int): HttpURLConnection =
        (URL(target.address).openConnection() as HttpURLConnection).apply {
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            instanceFollowRedirects = false
            requestMethod = "POST"
            doOutput = true
            // Without a fixed length, HttpURLConnection repeats a POST on its own when the server hangs up.
            setFixedLengthStreamingMode(bodySize)
            setRequestProperty("Connection", "close")
            setRequestProperty("Authorization", "Bearer ${target.key}")
            setRequestProperty("anthropic-version", "2023-06-01")
            setRequestProperty("anthropic-beta", "experimental-cc-routine-2026-04-01")
            setRequestProperty("Content-Type", "application/json")
        }

    private fun deliver(connection: HttpURLConnection, body: ByteArray): String {
        val status = try {
            connection.outputStream.use { it.write(body) }
            connection.responseCode
        } catch (error: HttpRetryException) {
            error.responseCode()
        }
        if (status != HttpURLConnection.HTTP_OK) throw SendRejected(failureFor(status))
        return connection.inputStream.use(::conversationIn) ?: throw SendRejected(SendFailure.Unknown)
    }

    private fun failureFor(status: Int): SendFailure = when (status) {
        400 -> SendFailure.Rejected
        401, 404 -> SendFailure.Unrecognized
        403 -> SendFailure.Forbidden
        429 -> SendFailure.LimitReached
        500, 503 -> SendFailure.Unavailable
        else -> SendFailure.Unknown
    }

    /** Null when the answer is not the expected one. */
    private fun conversationIn(answer: InputStream): String? {
        val text = readLimited(answer) ?: return null
        val json = try {
            Json.parseToJsonElement(text)
        } catch (error: IllegalArgumentException) {
            return null
        } catch (error: StackOverflowError) {
            // The parser recurses on every nested array.
            return null
        }
        val url = (json as? JsonObject)?.get("claude_code_session_url") as? JsonPrimitive
        return url?.takeIf { it.isString }?.content?.takeIf(::isConversation)
    }

    /** Null when the answer is longer than [ANSWER_LIMIT]. */
    private fun readLimited(answer: InputStream): String? {
        val buffer = Buffer()
        val chunk = ByteArray(8_192)
        while (buffer.size <= ANSWER_LIMIT) {
            val count = answer.read(chunk)
            if (count < 0) return buffer.readUtf8()
            buffer.write(chunk, 0, count)
        }
        return null
    }
}
