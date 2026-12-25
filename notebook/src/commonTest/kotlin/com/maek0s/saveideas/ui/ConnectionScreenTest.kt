package com.maek0s.saveideas.ui

import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.InvalidConnection
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SignInFailed
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.sync.MemoryAccount
import com.maek0s.saveideas.sync.MemoryConnection
import com.maek0s.saveideas.sync.MemorySyncServer
import com.maek0s.saveideas.sync.MemorySyncStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext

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

    // Sincronización

    @Test
    fun saysHowLongAgoItSynchronized() {
        val minute = 60_000L
        val hour = 60 * minute
        val day = 24 * hour
        val synced = 1_000 * day
        val expected = listOf(
            0L to "Actualizado ahora mismo",
            minute - 1 to "Actualizado ahora mismo",
            minute to "Actualizado hace 1 minuto",
            2 * minute - 1 to "Actualizado hace 1 minuto",
            5 * minute to "Actualizado hace 5 minutos",
            hour - 1 to "Actualizado hace 59 minutos",
            hour to "Actualizado hace 1 hora",
            2 * hour to "Actualizado hace 2 horas",
            day - 1 to "Actualizado hace 23 horas",
            day to "Actualizado hace 1 día",
            40 * day to "Actualizado hace 40 días",
            // The clock of the device was put back.
            -1L to "Actualizado ahora mismo",
            -3 * day to "Actualizado ahora mismo",
        )
        for ((elapsed, text) in expected) assertEquals(text, syncNotice(SyncStatus.Ready(synced), synced + elapsed))
    }

    @Test
    fun saysTheStateOfTheSynchronization() {
        assertNull(syncNotice(SyncStatus.SignedOut, 0))
        assertEquals("Todavía no se ha sincronizado.", syncNotice(SyncStatus.Ready(null), 0))
        assertEquals("Sincronizando…", syncNotice(SyncStatus.Working, 0))
        assertEquals("Sin conexión. Se sincronizará después.", syncNotice(SyncStatus.Offline, 0))
        assertEquals("Vuelve a entrar con Google.", syncNotice(SyncStatus.Expired, 0))
        assertEquals("Actualiza SaveIdeas para seguir sincronizando.", syncNotice(SyncStatus.UpdateRequired, 0))
        assertEquals("“X” es demasiado larga para sincronizarla.", syncNotice(SyncStatus.TooLong("X"), 0))
    }

    @Test
    fun aLongTitleDoesNotHideWhatHappensToTheIdea() {
        val whole = "a".repeat(60)
        assertEquals("“$whole” es demasiado larga para sincronizarla.", syncNotice(SyncStatus.TooLong(whole), 0))
        assertEquals("“${"a".repeat(59)}…” es demasiado larga para sincronizarla.", syncNotice(SyncStatus.TooLong(whole + "a"), 0))
        // The cut leaves no half emoji and no space before the dots.
        val emoji = "a".repeat(58) + "\uD83D\uDE00" + "b".repeat(9)
        assertEquals("“${"a".repeat(58)}…” es demasiado larga para sincronizarla.", syncNotice(SyncStatus.TooLong(emoji), 0))
        val spaced = "a".repeat(58) + " " + "b".repeat(9)
        assertEquals("“${"a".repeat(58)}…” es demasiado larga para sincronizarla.", syncNotice(SyncStatus.TooLong(spaced), 0))
    }

    @Test
    fun asksBeforeSendingTheIdeasToAnotherAccount() {
        assertEquals("Las ideas de este dispositivo se subirán a persona@example.com.", otherAccountNotice("persona@example.com"))
        assertEquals("Las ideas de este dispositivo se subirán a otra cuenta.", otherAccountNotice(""))
    }

    @Test
    fun deletingAnIdeaSaysWhereItDisappears() {
        val here = "La idea se eliminará de este dispositivo."
        val later = "La idea se eliminará de este dispositivo y, si vuelves a entrar con la misma cuenta, también de los demás."
        // Never synchronized, as in the builds that cannot.
        assertEquals(here, deletionNotice(signedIn = false, confirming = false, synchronizedBefore = false))
        assertEquals(later, deletionNotice(signedIn = false, confirming = false, synchronizedBefore = true))
        assertEquals(later, deletionNotice(signedIn = true, confirming = true, synchronizedBefore = true))
        for (before in listOf(false, true)) {
            assertEquals("La idea se eliminará de todos tus dispositivos.", deletionNotice(signedIn = true, confirming = false, before))
        }
    }

    private class Access(test: TestScope, user: String? = null) {
        val account = MemoryAccount(user)
        val sync = NotebookSync(
            IdeaNotebook(MemoryRepository()), MemoryConnection(MemorySyncServer(), account) { 0 }, account,
            MemorySyncStore(), test.backgroundScope,
        ) { 0 }
        val access = SyncAccess(sync, test.backgroundScope)
    }

    private val signInFailure = "No se ha podido entrar con Google. Inténtalo de nuevo."

    @Test
    fun waitsForTheBrowserUntilTheSignInEnds() = runTest {
        val phone = Access(this)
        val answer = CompletableDeferred<Unit>()
        phone.account.signingIn = { answer.await() }
        phone.access.signIn()
        runCurrent()
        assertTrue(phone.access.signingIn)
        answer.complete(Unit)
        runCurrent()
        assertFalse(phone.access.signingIn)
        assertNull(phone.access.result?.text)
        assertEquals("ana", phone.account.user.value?.id)
    }

    @Test
    fun aFailedSignInSaysOnlyWhatIsMeantForTheUser() = runTest {
        val phone = Access(this)
        for ((error, text) in listOf(
            SignInFailed("Google no ha autorizado el acceso.") to "Google no ha autorizado el acceso.",
            IllegalStateException("Supabase could not be reached") to signInFailure,
        )) {
            phone.account.signingIn = { throw error }
            phone.access.signIn()
            assertNull(phone.access.result?.text)
            runCurrent()
            assertEquals(text, phone.access.result?.text)
            assertFalse(phone.access.signingIn)
        }
    }

    @Test
    fun tryingAgainCancelsTheEarlierSignInWithoutAnError() = runTest {
        val phone = Access(this)
        var ended = 0
        phone.account.signingIn = { try { awaitCancellation() } finally { ended++ } }
        phone.access.signIn()
        runCurrent()
        // This one already has its code, so it goes on for a while and then fails.
        val exchange = CompletableDeferred<Unit>()
        phone.account.signingIn = { withContext(NonCancellable) { exchange.await() }; error("no longer valid") }
        phone.access.signIn()
        runCurrent()
        assertEquals(1, ended)
        assertTrue(phone.access.signingIn)

        phone.account.signingIn = { awaitCancellation() }
        phone.access.signIn()
        runCurrent()
        exchange.complete(Unit)
        runCurrent()
        assertTrue(phone.access.signingIn)
        assertNull(phone.access.result?.text)
        assertFalse(phone.sync.signInFailed.value)
    }

    @Test
    fun aSignInCancelledFromAnotherScreenStopsWaitingWithoutAnError() = runTest {
        val phone = Access(this)
        phone.account.signingIn = { throw CancellationException("another screen began again") }
        phone.access.signIn()
        runCurrent()
        assertFalse(phone.access.signingIn)
        assertNull(phone.access.result?.text)
    }

    @Test
    fun signingOutEndsAWaitingSignIn() = runTest {
        val phone = Access(this, user = "ana")
        phone.account.signingIn = { awaitCancellation() }
        phone.access.signIn()
        runCurrent()
        phone.access.signOut()
        assertFalse(phone.access.signingIn)
        runCurrent()
        assertFalse(phone.access.signingOut)
        assertEquals(false, phone.access.result?.failed)
        assertNull(phone.account.user.value)
    }

    @Test
    fun signingOutSaysThatItWorked() = runTest {
        val phone = Access(this, user = "ana")
        phone.access.signOut()
        assertNull(phone.access.result?.text)
        runCurrent()
        assertEquals("Has cerrado la sesión.", phone.access.result?.text)
        phone.access.signIn()
        assertNull(phone.access.result?.text)
    }

    @Test
    fun aSessionThatCouldNotBeDeletedCanBeDeletedLater() = runTest {
        val phone = Access(this, user = "ana")
        phone.account.signingOut = { error("The stored session could not be deleted") }
        phone.access.signOut()
        assertTrue(phone.access.signingOut)
        runCurrent()
        assertFalse(phone.access.signingOut)
        assertTrue(phone.access.sessionLeft)

        phone.account.signingOut = {}
        phone.access.signOut()
        runCurrent()
        assertFalse(phone.access.sessionLeft)
    }

    @Test
    fun anUndeletedSessionIsOnlyForgottenWhenItIsReplacedOrDeleted() = runTest {
        val phone = Access(this, user = "ana")
        phone.account.signingOut = { error("The stored session could not be deleted") }
        phone.access.signOut()
        runCurrent()
        phone.account.user.value = null

        val answer = CompletableDeferred<Unit>()
        phone.account.signingIn = { answer.await(); error("no network") }
        phone.access.signIn()
        runCurrent()
        assertTrue(phone.access.sessionLeft)
        answer.complete(Unit)
        runCurrent()
        assertTrue(phone.access.sessionLeft)

        phone.account.signingIn = {}
        phone.access.signIn()
        runCurrent()
        assertFalse(phone.access.sessionLeft)
    }

    @Test
    fun onlyWhatTheUserAskedForIsReadAloud() = runTest {
        val phone = Access(this, user = "ana")
        val ready = SyncStatus.Ready(0)
        assertFalse(phone.access.announces(ready))
        assertFalse(phone.access.announces(SyncStatus.Working))
        for (problem in listOf(SyncStatus.Offline, SyncStatus.Expired, SyncStatus.UpdateRequired, SyncStatus.TooLong("X"))) {
            assertTrue(phone.access.announces(problem))
        }

        phone.access.syncNow()
        assertTrue(phone.access.announces(ready))
        // From here on the text only changes with the clock.
        phone.access.resultRead()
        assertFalse(phone.access.announces(ready))

        phone.access.signIn()
        assertTrue(phone.access.announces(ready))
    }

    @Test
    fun aFailureNobodySawIsShownOnce() = runTest {
        val phone = Access(this)
        phone.access.showUnseenFailure()
        assertNull(phone.access.result?.text)
        phone.account.finishing = { error("no network") }
        runCatching { phone.sync.finishSignIn("code") }

        phone.access.showUnseenFailure()
        assertEquals(signInFailure, phone.access.result?.text)
        phone.access.resultShown(screen = 1)
        phone.access.showUnseenFailure()
        // The same screen after rotating it, and one that is opened later.
        assertEquals(signInFailure, phone.access.resultFor(screen = 1)?.text)
        assertNull(phone.access.resultFor(screen = 2))

        // The next failure has not been read, although it says the same.
        phone.account.signingIn = { error("no network") }
        phone.access.signIn()
        runCurrent()
        assertEquals(signInFailure, phone.access.resultFor(screen = 2)?.text)
    }
}
