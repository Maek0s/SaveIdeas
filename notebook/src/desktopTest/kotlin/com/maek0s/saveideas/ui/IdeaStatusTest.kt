package com.maek0s.saveideas.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.IdeaDraft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

@OptIn(ExperimentalComposeUiApi::class)
class IdeaStatusTest {
    @Test
    fun theStateOfAStoredIdeaChangesWithoutSaving() {
        val notebook = IdeaNotebook(MemoryRepository())
        val id = runBlocking { notebook.save(IdeaDraft("Luz", "Detalle"), null).idea.id }
        var time = 0L
        val scene = ImageComposeScene(400, 700) { SaveIdeasApp(notebook, openIdeaId = id) }
        fun frames() = repeat(20) { scene.render(time); time += 16_000_000 }
        fun pressStatus() {
            // At the end of the bar: with nothing written there is no button to save.
            val status = Offset(330f, 31f)
            scene.sendPointerEvent(PointerEventType.Press, status)
            frames()
            scene.sendPointerEvent(PointerEventType.Release, status)
            frames()
        }
        fun stored() = notebook.contents.value!!.ideas.single().unfinished
        try {
            frames()
            pressStatus()
            assertEquals(true, stored())
            pressStatus()
            assertEquals(false, stored())
        } finally {
            scene.close()
        }
    }
}
