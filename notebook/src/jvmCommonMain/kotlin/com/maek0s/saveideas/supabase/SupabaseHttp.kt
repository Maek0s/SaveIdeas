package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.infrastructure.readLimited
import java.io.IOException
import java.net.HttpRetryException
import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** A Supabase project and the key that identifies the app, which is not a secret but does not belong in a log. */
data class SupabaseConfiguration(val url: String, val publishableKey: String) {
    override fun toString() = "SupabaseConfiguration"
}

/** [text] is empty unless [status] is 200. */
internal class SupabaseAnswer(val status: Int, val text: String)

/** Sends each request once. Its failures say nothing of what was sent or received, which may be secret. */
internal class SupabaseHttp(
    private val configuration: SupabaseConfiguration,
    /** For the whole request. */
    private val timeoutMillis: Long = 25_000,
) {
    val url = configuration.url.trimEnd('/')

    /** The blocking calls: whoever waits for one can leave before it ends. */
    private val calls = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    init {
        val address = URI(url)
        // Without encryption only the tests, in this same device.
        require(address.scheme == "https" || address.scheme == "http" && address.host == "localhost") {
            "The address of Supabase must use HTTPS"
        }
    }

    /** Throws [IOException] when there is no answer, it is longer than [limit] bytes or it takes too long. */
    suspend fun post(path: String, body: String, limit: Long, token: String? = null): SupabaseAnswer =
        withContext(Dispatchers.IO) {
            val call = Call(path, body.encodeToByteArray(), limit, token)
            val answer = calls.async { call.run() }
            try {
                withTimeoutOrNull(timeoutMillis) { answer.await() } ?: throw IOException("Supabase took too long")
            } finally {
                // Apart: in the middle of an answer, Java waits for the read in progress, which has its own limit.
                if (!answer.isCompleted) calls.launch { call.abandon() }
            }
        }

    private inner class Call(path: String, private val body: ByteArray, private val limit: Long, private val token: String?) {
        private val connection = URI(url + path).toURL().openConnection() as HttpURLConnection

        @Volatile
        private var abandoned = false

        fun abandon() {
            abandoned = true
            connection.disconnect()
        }

        fun run(): SupabaseAnswer = try {
            prepare()
            // Disconnecting does nothing while the connection is being opened.
            connection.connect()
            checkWanted()
            val status = deliver()
            val text = if (status == HttpURLConnection.HTTP_OK) {
                connection.inputStream.use { it.readLimited(limit, ::checkWanted) } ?: throw IOException()
            } else {
                ""
            }
            SupabaseAnswer(status, text)
        } catch (error: Exception) {
            // Java can quote the headers in its messages.
            throw IOException("Supabase could not be reached (${error.javaClass.simpleName})")
        } finally {
            connection.disconnect()
        }

        private fun prepare() = connection.apply {
            connectTimeout = timeoutMillis.toInt()
            readTimeout = timeoutMillis.toInt()
            // The tokens must not reach another server.
            instanceFollowRedirects = false
            requestMethod = "POST"
            doOutput = true
            // Without a fixed length, HttpURLConnection repeats a POST on its own when the server hangs up.
            setFixedLengthStreamingMode(body.size)
            setRequestProperty("Connection", "close")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("apikey", configuration.publishableKey)
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }

        private fun deliver(): Int = try {
            connection.outputStream.use { it.write(body) }
            connection.responseCode
        } catch (error: HttpRetryException) {
            error.responseCode()
        }

        private fun checkWanted() {
            if (abandoned) throw IOException()
        }
    }
}

/** Reads the JSON object in [text] and turns any surprise into one error that does not quote it. */
internal fun <T> readAnswer(text: String, read: (JsonObject) -> T): T = try {
    read(Json.parseToJsonElement(text) as JsonObject)
} catch (_: RuntimeException) {
    throw IOException("Supabase sent an unexpected answer")
} catch (_: StackOverflowError) {
    // The parser recurses on every nested array.
    throw IOException("Supabase sent an unexpected answer")
}

internal fun JsonObject.text(name: String): String = (getValue(name) as JsonPrimitive).also { require(it.isString) }.content
