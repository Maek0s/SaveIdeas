package com.maek0s.saveideas.sync

import com.maek0s.saveideas.supabase.SessionVault
import com.maek0s.saveideas.supabase.SupabaseConfiguration
import com.maek0s.saveideas.supabase.SupabaseSession
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer

private const val LINK = "saveideas://auth-callback"
private const val ANSWER =
    """{"access_token":"a","refresh_token":"r","expires_in":3600,"user":{"id":"user-1","email":"persona@example.com"}}"""

/** The link, the browser and the real session together, each in its thread as in the app. */
class AuthCallbackTest {
    /** Repeats a sign-in that waits for the browser, because the order of the threads changes, and checks its end. */
    private fun assertSignsIn(code: String, deliver: AuthCallback.(screen: Job) -> Unit) = runBlocking {
        repeat(40) {
            MockWebServer().use { server ->
                server.start()
                server.enqueue(MockResponse().setBody(ANSWER))
                val opened = CompletableDeferred<Unit>()
                val browser = AndroidBrowser { opened.complete(Unit) }
                val configuration = SupabaseConfiguration("http://localhost:${server.port}", "clave-de-prueba")
                val session = SupabaseSession(configuration, NoVault, browser, System::currentTimeMillis)
                val app = CoroutineScope(SupervisorJob() + Dispatchers.Default)
                val callback = AuthCallback(browser, app) { session.finishSignIn(it) }
                val screen = app.launch { runCatching { session.signIn() } }
                opened.await()

                callback.deliver(screen)

                withTimeout(5_000) { session.user.first { it != null } }
                withTimeout(5_000) { app.coroutineContext[Job]!!.children.toList().joinAll() }
                assertEquals(1, server.requestCount)
                assertContains(server.takeRequest().body.readUtf8(), "\"$code\"")
                app.cancel()
            }
        }
    }

    @Test
    fun aSecondLinkDoesNotTakeTheSignInOfTheFirst() = assertSignsIn("first") {
        receive("$LINK?code=first")
        receive("$LINK?code=second")
    }

    @Test
    fun aCodeThatArrivesAsTheScreenClosesIsUsed() = assertSignsIn("code-secret") { screen ->
        screen.cancel()
        receive("$LINK?code=code-secret")
    }

    @Test
    fun aScreenThatClosesJustAfterTheCodeDoesNotLoseIt() = assertSignsIn("code-secret") { screen ->
        receive("$LINK?code=code-secret")
        screen.cancel()
    }

    private object NoVault : SessionVault {
        override suspend fun read(): String? = null
        override suspend fun write(text: String) = Unit
        override suspend fun clear() = Unit
    }
}
