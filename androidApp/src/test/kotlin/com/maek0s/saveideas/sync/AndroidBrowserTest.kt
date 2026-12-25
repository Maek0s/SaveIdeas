package com.maek0s.saveideas.sync

import com.maek0s.saveideas.application.sync.SignInFailed
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

private const val LINK = "saveideas://auth-callback"

@OptIn(ExperimentalCoroutinesApi::class)
class AndroidBrowserTest {
    private val opened = mutableListOf<String>()
    private val browser = AndroidBrowser { opened += it }

    /** The codes that reached the sign-in the system cut off. */
    private val finished = mutableListOf<String>()

    private fun TestScope.callback() = AuthCallback(browser, backgroundScope) { finished += it }

    private fun TestScope.signIn() =
        async { runCatching { browser.authorize { "https://ejemplo.supabase.co/?to=$it" } } }.also { runCurrent() }

    @Test
    fun theWaitingSignInGetsTheCode() = runTest {
        val code = signIn()
        assertEquals(listOf("https://ejemplo.supabase.co/?to=$LINK"), opened)

        assertTrue(callback().receive("$LINK?code=code-secret"))

        assertEquals("code-secret", code.await().getOrThrow())
        runCurrent()
        assertEquals(emptyList(), finished)
    }

    @Test
    fun withoutAWaitingSignInTheCodeEndsTheOneThatWasCutOff() = runTest {
        assertTrue(callback().receive("$LINK?code=code-secret"))
        runCurrent()

        assertEquals(listOf("code-secret"), finished)
    }

    @Test
    fun aSecondCodeDoesNotReachTheSameSignIn() = runTest {
        val code = signIn()
        callback().receive("$LINK?code=one")
        callback().receive("$LINK?code=two")
        runCurrent()

        assertEquals("one", code.await().getOrThrow())
        // SupabaseSession ignores it: no sign-in waits for a code any more.
        assertEquals(listOf("two"), finished)
    }

    @Test
    fun aSignInWhoseScreenClosedDoesNotKeepTheCode() = runTest {
        val code = signIn()
        code.cancel()
        runCurrent()

        callback().receive("$LINK?code=code-secret")
        runCurrent()

        assertEquals(listOf("code-secret"), finished)
    }

    @Test
    fun aFailureWithoutAScreenIsQuiet() = runTest {
        val callback = AuthCallback(browser, backgroundScope) { error("no network") }

        assertTrue(callback.receive("$LINK?code=code-secret"))
        runCurrent()
    }

    @Test
    fun aRefusalEndsTheWaitingSignIn() = runTest {
        val code = signIn()

        assertTrue(callback().receive("$LINK?error=access_denied&error_description=No"))

        val error = code.await().exceptionOrNull()
        assertTrue(error is SignInFailed)
        assertEquals("Google no ha autorizado el acceso.", error.message)

        callback().receive("$LINK?error=access_denied")
        runCurrent()
        assertEquals(emptyList(), finished)
    }

    @Test
    fun anyOtherLinkIsIgnored() = runTest {
        val code = signIn()

        listOf(
            null,
            "",
            LINK,
            "$LINK?",
            "$LINK?code=",
            "$LINK?code=one&code=two",
            "$LINK?code=a%20b",
            "$LINK?code=${"a".repeat(5_000)}",
            "$LINK#code=code-secret",
            "$LINK/more?code=code-secret",
            "$LINK:80?code=code-secret",
            "saveideas://persona@auth-callback?code=code-secret",
            "saveideas://auth-callback.example.com?code=code-secret",
            "saveideas://reminder?code=code-secret",
            "saveideas:auth-callback?code=code-secret",
            "https://auth-callback?code=code-secret",
            " $LINK?code=code-secret",
        ).forEach { link -> assertFalse(callback().receive(link), link?.take(60)) }
        runCurrent()

        assertFalse(code.isCompleted)
        assertEquals(emptyList(), finished)
        code.cancel()
    }

    @Test
    fun aNewSignInEndsTheEarlierWait() = runTest {
        val first = signIn()
        val second = signIn()

        assertTrue(first.await().exceptionOrNull() is CancellationException)
        callback().receive("$LINK?code=code-secret")

        assertEquals("code-secret", second.await().getOrThrow())
    }

    @Test
    fun theWaitEndsAfterTenMinutes() = runTest {
        val code = signIn()

        assertTrue(code.await().exceptionOrNull() is SignInFailed)

        assertEquals(10 * 60_000L, currentTime)
        callback().receive("$LINK?code=code-secret")
        runCurrent()
        assertEquals(listOf("code-secret"), finished)
    }

    @Test
    fun withoutABrowserNothingWaits() = runTest {
        val browser = AndroidBrowser { throw SignInFailed("No hay ningún navegador para entrar con Google.") }

        assertFailsWith<SignInFailed> { browser.authorize { it } }

        assertTrue(AuthCallback(browser, backgroundScope) { finished += it }.receive("$LINK?code=code-secret"))
        runCurrent()
        assertEquals(listOf("code-secret"), finished)
    }
}
