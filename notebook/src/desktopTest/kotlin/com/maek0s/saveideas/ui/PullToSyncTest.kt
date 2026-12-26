package com.maek0s.saveideas.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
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
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel

@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class PullToSyncTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val scenes = mutableListOf<ImageComposeScene>()

    @AfterTest
    fun close() {
        scenes.forEach { it.close() }
        scope.cancel()
    }

    private inner class Phone(user: String? = "ana", pullToSync: Boolean = true) {
        private val account = MemoryAccount(user)
        val connection = MemoryConnection(MemorySyncServer(), account) { 0 }
        private val notebook = IdeaNotebook(MemoryRepository())
        private val sync = NotebookSync(notebook, connection, account, MemorySyncStore(), scope) { 0 }
        private val access = SyncAccess(sync, scope)
        private var time = 0L
        private val scene = ImageComposeScene(400, 700) {
            SaveIdeasApp(notebook, sync = access, pullToSync = pullToSync)
        }.also(scenes::add)

        fun frames(count: Int = 5): ByteArray {
            repeat(count) { scene.render(time); time += 16_000_000 }
            return scene.render(time).peekPixels()!!.buffer.bytes
        }

        private fun touch(type: PointerEventType, y: Float) {
            scene.sendPointerEvent(type, Offset(200f, y), timeMillis = time / 1_000_000, type = PointerType.Touch)
            frames(1)
        }

        /** Moves the finger from the middle of the list through each of [heights] and lifts it. */
        fun drag(vararg heights: Int, whilePulled: () -> Unit = {}) {
            var y = 300f
            touch(PointerEventType.Press, y)
            for (height in heights) {
                val step = (300 + height - y) / 10
                repeat(10) { y += step; touch(PointerEventType.Move, y) }
            }
            whilePulled()
            touch(PointerEventType.Release, y)
            frames()
        }

        /** The requests that [action] causes. */
        fun requestsOf(action: () -> Unit): Int {
            frames()
            val before = connection.requests.size
            action()
            return connection.requests.size - before
        }
    }

    @Test
    fun pullingTheListSynchronizes() {
        val phone = Phone()
        assertEquals(1, phone.requestsOf { phone.drag(250) })
    }

    @Test
    fun aShortPullDoesNothing() {
        val phone = Phone()
        assertEquals(0, phone.requestsOf { phone.drag(60) })
    }

    @Test
    fun pushingTheListBackCancels() {
        val phone = Phone()
        assertEquals(0, phone.requestsOf { phone.drag(250, 0) })
    }

    @Test
    fun pullingUpDoesNothing() {
        val phone = Phone()
        assertEquals(0, phone.requestsOf { phone.drag(-200) })
    }

    @Test
    fun pullingAgainWhileItSynchronizesAsksOnce() {
        val phone = Phone()
        phone.frames()
        phone.connection.before = { awaitCancellation() }
        assertEquals(1, phone.requestsOf { phone.drag(250); phone.drag(250) })
    }

    @Test
    fun theListMovesOnlyWithAnAccountAndATouchScreen() {
        fun movesWhilePulled(phone: Phone): Boolean {
            val still = phone.frames(20)
            var pulled = still
            phone.drag(100) { pulled = phone.frames(1) }
            return !pulled.contentEquals(still)
        }
        assertEquals(true, movesWhilePulled(Phone()))
        assertFalse(movesWhilePulled(Phone(user = null)))
        assertFalse(movesWhilePulled(Phone(pullToSync = false)))
    }

    @Test
    fun theListGoesBackAfterAShortPull() {
        val phone = Phone()
        val still = phone.frames(20)
        phone.drag(60)
        assertContentEquals(still, phone.frames(60))
    }
}
