package com.maek0s.saveideas.supabase

import com.maek0s.saveideas.application.sync.SyncUser
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

internal const val REDIRECT = "saveideas://auth-callback"
internal const val HOUR = 3_600_000L
internal val PERSON = SyncUser("user-1", "persona@example.com")
internal val OTHER_PERSON = SyncUser("user-2", "otra@example.com")

internal class MemoryVault(var text: String? = null) : SessionVault {
    /** Runs before each write and may fail or wait. */
    var beforeWrite: suspend (String) -> Unit = {}
    var failsToClear = false

    override suspend fun read(): String? = text

    override suspend fun write(text: String) {
        beforeWrite(text)
        this.text = text
    }

    override suspend fun clear() {
        if (failsToClear) error("The vault is locked.")
        text = null
    }
}

/** Opens no browser: it remembers the address and answers with a code. */
internal class FakeBrowser(private val answer: suspend () -> String = { "code-secret" }) : GoogleBrowser {
    var address: String? = null

    override suspend fun authorize(address: (redirectTo: String) -> String): String {
        this.address = address(REDIRECT)
        return answer()
    }
}

internal fun MockWebServer.configuration() = SupabaseConfiguration("http://localhost:$port", "clave-de-prueba")

internal fun MockWebServer.http(timeoutMillis: Long = 5_000) = SupabaseHttp(configuration(), timeoutMillis)

/** What Supabase answers when it opens or renews a session; its tokens are access-[name] and refresh-[name]. */
internal fun sessionAnswer(name: String, user: SyncUser = PERSON) = MockResponse().setBody(
    """
    {"access_token":"access-$name","token_type":"bearer","expires_in":3600,"expires_at":1,
    "refresh_token":"refresh-$name","user":{"id":"${user.id}","aud":"authenticated","email":"${user.email}"}}
    """.trimIndent(),
)

internal fun status(code: Int) = MockResponse().setResponseCode(code).setBody("{}")

internal fun RecordedRequest.json(): JsonObject = Json.parseToJsonElement(body.readUtf8()).jsonObject
