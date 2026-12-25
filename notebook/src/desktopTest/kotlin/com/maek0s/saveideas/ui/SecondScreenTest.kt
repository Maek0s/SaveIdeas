package com.maek0s.saveideas.ui

import androidx.compose.ui.ImageComposeScene
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.sync.MemoryAccount
import com.maek0s.saveideas.sync.MemoryConnection
import com.maek0s.saveideas.sync.MemorySyncServer
import com.maek0s.saveideas.sync.MemorySyncStore
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking

/** Android closes the screen and opens another one when it is rotated; both must show the same. */
class SecondScreenTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val account = MemoryAccount(null)
    private val sync = NotebookSync(
        IdeaNotebook(MemoryRepository()), MemoryConnection(MemorySyncServer(), account) { 0 }, account, MemorySyncStore(), scope,
    ) { 0 }
    private val access = SyncAccess(sync, scope)

    @AfterTest
    fun close() = scope.cancel()

    /** What a new connection screen shows, which is then closed by the system and not by the user. */
    private fun screen(): ByteArray {
        val scene = ImageComposeScene(400, 400) {
            NotebookTheme { ConnectionScreen(null, null, access, onClose = {}, handleBack = { _, _ -> }) }
        }
        return try {
            scene.render()
            // Again, with what the effects changed.
            scene.render(1_000_000_000).peekPixels()!!.buffer.bytes
        } finally {
            scene.close()
        }
    }

    private fun assertSameInASecondScreen(change: () -> Unit) {
        val before = screen()
        change()
        val first = screen()
        assertFalse(first.contentEquals(before))
        assertContentEquals(first, screen())
    }

    @Test
    fun seesThatTheBrowserIsOpen() {
        account.signingIn = { awaitCancellation() }
        assertSameInASecondScreen(access::signIn)
    }

    @Test
    fun seesTheSessionThatCouldNotBeDeleted() {
        account.signingOut = { error("The stored session could not be deleted") }
        assertSameInASecondScreen(access::signOut)
    }

    @Test
    fun seesAnErrorUntilTheUserLeaves() {
        account.signingIn = { error("no network") }
        assertSameInASecondScreen(access::signIn)
        val withError = screen()
        access.leaveScreen()
        assertFalse(screen().contentEquals(withError))
    }

    @Test
    fun seesAFailureFromBeforeARestart() {
        account.finishing = { error("no network") }
        assertSameInASecondScreen { runBlocking { runCatching { sync.finishSignIn("code") } } }
    }
}
