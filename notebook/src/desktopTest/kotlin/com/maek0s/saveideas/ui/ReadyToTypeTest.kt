package com.maek0s.saveideas.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.Dictation
import com.maek0s.saveideas.application.DictationState
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.IdeaDraft
import java.awt.event.KeyEvent as AwtKeyEvent
import javax.swing.JPanel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

/** Fields that are already focused, with the cursor in place, when they appear. */
@OptIn(ExperimentalComposeUiApi::class, InternalComposeUiApi::class)
class ReadyToTypeTest {
    private val notebook = IdeaNotebook(MemoryRepository())

    private inner class Screen(content: @Composable () -> Unit) {
        private var time = 0L
        val scene = ImageComposeScene(400, 700, content = content)

        fun frames() {
            repeat(20) { scene.render(time); time += 16_000_000 }
        }

        fun press(x: Float, y: Float) {
            for (type in listOf(PointerEventType.Press, PointerEventType.Release)) {
                scene.sendPointerEvent(type, Offset(x, y))
                frames()
            }
        }

        fun type(letter: Char) {
            val typed = AwtKeyEvent(JPanel(), AwtKeyEvent.KEY_TYPED, 0, 0, AwtKeyEvent.VK_UNDEFINED, letter)
            scene.sendKeyEvent(KeyEvent(Key.Unknown, KeyEventType.Unknown, letter.code, nativeEvent = typed))
            frames()
        }
    }

    @Test
    fun aNewProjectStartsWithTheTitle() {
        val id = runBlocking { notebook.save(IdeaDraft("Recetas", "Detalle"), null).idea.id }
        val screen = Screen { SaveIdeasApp(notebook, openIdeaId = id) }
        screen.frames()
        screen.press(75f, 183f)
        screen.press(175f, 307f)
        screen.type('!')
        screen.press(100f, 466f)

        val contents = notebook.contents.value!!
        assertEquals("Recetas!", contents.projects.single().name)
        assertEquals(contents.projects.single().id, contents.ideas.single().projectId)
    }

    @Test
    fun theBellSetsTheUsualReminder() {
        val id = runBlocking { notebook.save(IdeaDraft("Recetas", "Detalle"), null).idea.id }
        val screen = Screen { SaveIdeasApp(notebook, openIdeaId = id) }
        screen.frames()
        screen.press(286f, 183f)
        assertNotNull(notebook.contents.value!!.ideas.single().remindAt)
    }

    @Test
    fun theTitleComesAfterDictating() {
        val dictation = object : Dictation {
            override val state = MutableStateFlow(DictationState(listening = true, text = "un filtro"))
            override fun start(hints: List<String>) = Unit
            override fun stop() = Unit
            override fun cancel() = Unit
        }
        val screen = Screen { QuickCaptureApp(notebook, {}, dictation = dictation) }
        screen.frames()
        dictation.state.value = DictationState(text = "un filtro. por fecha")
        screen.frames()
        screen.type('L')
        screen.press(317f, 526f)

        val idea = notebook.contents.value!!.ideas.single()
        assertEquals("L", idea.title)
        assertEquals("Un filtro. por fecha", idea.details)
    }
}
