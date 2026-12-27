package com.maek0s.saveideas.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.IdeaDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.runBlocking

/** Leaving the editor with something written, by pressing where each button is. */
@OptIn(ExperimentalComposeUiApi::class)
class UnsavedChangesTest {
    private val notebook = IdeaNotebook(MemoryRepository())
    private val back = Offset(40f, 31f)
    private val discard = Offset(221f, 400f)
    private val save = Offset(317f, 400f)

    private fun press(places: List<Offset>, content: @Composable () -> Unit) {
        var time = 0L
        val scene = ImageComposeScene(400, 700, content = content)
        fun frames() = repeat(20) { scene.render(time); time += 16_000_000 }
        try {
            frames()
            for (place in places) {
                scene.sendPointerEvent(PointerEventType.Press, place)
                frames()
                scene.sendPointerEvent(PointerEventType.Release, place)
                frames()
            }
        } finally {
            scene.close()
        }
    }

    /** Turns the text into a list, which is a change that needs no keyboard, and answers with [answer]. */
    private fun detailsAfter(answer: Offset?): String {
        val id = runBlocking { notebook.save(IdeaDraft("Luz", "Detalle"), null).idea.id }
        press(listOfNotNull(Offset(48f, 483f), back, answer)) { SaveIdeasApp(notebook, openIdeaId = id) }
        return notebook.contents.value!!.ideas.single().details
    }

    @Test
    fun askingChangesNothing() = assertEquals("Detalle", detailsAfter(answer = null))

    @Test
    fun theChangesCanBeSavedWhenLeaving() = assertEquals("• Detalle", detailsAfter(save))

    @Test
    fun theChangesCanBeDiscarded() = assertEquals("Detalle", detailsAfter(discard))

    @Test
    fun anIdeaWithoutATitleGoesBackToTheEditor() {
        var closed = false
        press(listOf(Offset(44f, 478f), Offset(358f, 139f), save)) { QuickCaptureApp(notebook, { closed = true }) }
        assertFalse(closed)
        assertEquals(0, notebook.contents.value!!.ideas.size)
    }

    @Test
    fun anIdeaWithoutATitleCanBeDiscarded() {
        var closed = false
        press(listOf(Offset(44f, 478f), Offset(358f, 139f), discard)) { QuickCaptureApp(notebook, { closed = true }) }
        assertEquals(true, closed)
    }
}
