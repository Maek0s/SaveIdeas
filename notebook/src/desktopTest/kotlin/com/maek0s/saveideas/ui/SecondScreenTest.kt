package com.maek0s.saveideas.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.runtime.saveable.SaveableStateRegistry
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SyncState
import com.maek0s.saveideas.sync.MemoryAccount
import com.maek0s.saveideas.sync.MemoryConnection
import com.maek0s.saveideas.sync.MemorySyncServer
import com.maek0s.saveideas.sync.MemorySyncStore
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** Android closes the screen and opens another one when it is rotated; both must show the same. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class SecondScreenTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val account = MemoryAccount(null)
    private val connection = MemoryConnection(MemorySyncServer(), account) { 0 }
    private val store = MemorySyncStore()
    private val sync = NotebookSync(
        IdeaNotebook(MemoryRepository()), connection, account, store, scope,
    ) { 0 }
    private val access = SyncAccess(sync, scope)

    @AfterTest
    fun close() = scope.cancel()

    /** A connection screen; [saved] is what Android kept of the one it takes the place of. */
    private inner class Screen(saved: Map<String, List<Any?>>? = null) {
        private val registry = SaveableStateRegistry(saved) { true }
        private var time = 0L
        private val scene = ImageComposeScene(400, 400) {
            CompositionLocalProvider(LocalSaveableStateRegistry provides registry) {
                NotebookTheme { ConnectionScreen(null, null, access, onClose = {}, handleBack = { _, _ -> }) }
            }
        }

        fun pixels(): ByteArray {
            // Several times, with what the effects changed.
            repeat(3) { scene.render(time); time += 1_000_000_000 }
            return scene.render(time).peekPixels()!!.buffer.bytes
        }

        fun press(key: Key) {
            for (type in listOf(KeyEventType.KeyDown, KeyEventType.KeyUp)) scene.sendKeyEvent(KeyEvent(key, type))
            pixels()
        }

        /** Closed by the system, not by the user. */
        fun close(): Map<String, List<Any?>> = registry.performSave().also { scene.close() }
    }

    /** What a screen that the user opens now shows. */
    private fun opened(): ByteArray = Screen().run { pixels().also { close() } }

    private fun assertSameAfterRotating(change: () -> Unit) {
        val before = opened()
        change()
        val first = Screen()
        val shown = first.pixels()
        assertFalse(shown.contentEquals(before))
        val second = Screen(first.close())
        assertContentEquals(shown, second.pixels())
        second.close()
    }

    @Test
    fun seesThatTheBrowserIsOpen() {
        account.signingIn = { awaitCancellation() }
        assertSameAfterRotating(access::signIn)
    }

    @Test
    fun seesTheSessionThatCouldNotBeDeleted() {
        account.signingOut = { error("The stored session could not be deleted") }
        assertSameAfterRotating(access::signOut)
    }

    @Test
    fun seesAnErrorUntilTheScreenIsOpenedAgain() {
        val before = opened()
        account.signingIn = { error("no network") }
        assertSameAfterRotating(access::signIn)
        // However the earlier one was closed: a reminder or the list of recent apps say nothing.
        assertContentEquals(before, opened())
    }

    @Test
    fun seesAFailureFromBeforeARestart() {
        val before = opened()
        account.finishing = { error("no network") }
        assertSameAfterRotating { runBlocking { runCatching { sync.finishSignIn("code") } } }
        assertContentEquals(before, opened())
    }

    @Test
    fun theKeyboardGoesOnFromSigningInToSynchronizing() {
        val screen = Screen()
        screen.pixels()
        // Back and then the button to sign in.
        repeat(2) { screen.press(Key.Tab) }
        screen.press(Key.Enter)
        assertEquals("ana", account.user.value?.id)
        val asked = connection.requests.size
        screen.press(Key.Enter)
        assertEquals(asked + 1, connection.requests.size)
        screen.close()
    }

    @Test
    fun aSecondEnterDoesNotSendTheIdeasToAnotherAccount() {
        store.state = SyncState("luis")
        val screen = Screen()
        screen.pixels()
        repeat(2) { screen.press(Key.Tab) }
        screen.press(Key.Enter)
        assertEquals("ana", account.user.value?.id)
        assertTrue(sync.confirmAccount.value)
        screen.press(Key.Enter)
        assertTrue(sync.confirmAccount.value)
        screen.close()
    }
}
