package com.maek0s.saveideas.ui

import com.maek0s.saveideas.application.InvalidConnection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class ConnectionScreenTest {
    @Test
    fun backCancelsAConfirmationBeforeClosing() {
        assertEquals(BackStep.Close, backStep(working = false, deletingConnection = false, deletingToken = false))
        assertEquals(BackStep.KeepToken, backStep(working = false, deletingConnection = false, deletingToken = true))
        // Its confirmation fills the screen, so it is the one on view even if the other is also open.
        for (deletingToken in listOf(false, true)) {
            assertEquals(BackStep.KeepConnection, backStep(working = false, deletingConnection = true, deletingToken))
        }
    }

    @Test
    fun backWaitsWhileSomethingIsBeingSaved() {
        for (deletingConnection in listOf(false, true)) for (deletingToken in listOf(false, true)) {
            assertEquals(BackStep.Wait, backStep(working = true, deletingConnection, deletingToken))
        }
    }

    @Test
    fun offersToDeleteATokenThatIsDamaged() {
        assertFalse(canDeleteToken(saved = false, rejected = false))
        assertTrue(canDeleteToken(saved = true, rejected = false))
        assertTrue(canDeleteToken(saved = true, rejected = true))
        // A damaged file does not count as a saved token, but it does cause the notice.
        assertTrue(canDeleteToken(saved = false, rejected = true))
    }

    @Test
    fun aRejectedTokenIsNotAnnouncedAsSaved() {
        assertNull(tokenNotice(rejected = false, justSaved = false))
        assertEquals(TokenNotice.Saved, tokenNotice(rejected = false, justSaved = true))
        assertEquals(TokenNotice.Rejected, tokenNotice(rejected = true, justSaved = false))
        assertEquals(TokenNotice.Rejected, tokenNotice(rejected = true, justSaved = true))
    }

    @Test
    fun savingTheConnectionDoesNotDropATypedToken() {
        for (nothingTyped in listOf("", "  ")) assertNull(unsavedTokenNotice(nothingTyped))
        assertEquals("Conexión guardada. Falta guardar el token.", unsavedTokenNotice("github_pat_prueba"))
        // It would not be accepted, but it was typed.
        assertEquals("Conexión guardada. Falta guardar el token.", unsavedTokenNotice("otra cosa"))
    }

    @Test
    fun makesOneChangeAtATime() = runTest {
        var started = 0
        val changes = ConnectionChanges(this) { started++ }
        val answer = CompletableDeferred<Unit>()
        val results = mutableListOf<String?>()

        changes.run("No se pudo.", { answer.await() }) { results += it }
        assertTrue(changes.working)
        changes.run("No se pudo.", { error("must not start") }) { results += "second" }
        assertEquals(1, started)
        runCurrent()
        assertTrue(changes.working)
        assertEquals(emptyList(), results)

        answer.complete(Unit)
        runCurrent()
        assertFalse(changes.working)
        assertEquals(listOf<String?>(null), results)
    }

    @Test
    fun canBeUsedAgainAfterAFailedChange() = runTest {
        var started = 0
        val changes = ConnectionChanges(this) { started++ }
        val results = mutableListOf<String?>()

        changes.run("No se pudo.", { throw IllegalStateException("detalle interno") }) { results += it }
        runCurrent()
        assertFalse(changes.working)
        changes.run("No se pudo.", { throw InvalidConnection("Revisa el token.") }) { results += it }
        runCurrent()
        assertFalse(changes.working)
        assertEquals(listOf<String?>("No se pudo.", "Revisa el token."), results)
        assertEquals(2, started)
    }
}
