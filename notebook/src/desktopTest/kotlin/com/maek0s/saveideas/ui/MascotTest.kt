package com.maek0s.saveideas.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalComposeUiApi::class)
class MascotTest {
    @Test
    fun everyMoodIsDrawnAndLooksDifferent() {
        val drawings = MascotMood.entries.map { mood ->
            val scene = ImageComposeScene(100, 100) { NotebookTheme { Mascot(mood, Modifier.fillMaxSize()) } }
            try {
                // A moment in the middle of the loop, when everything that moves is visible.
                scene.render(0)
                val pixels = scene.render(600_000_000).toComposeImageBitmap().toPixelMap()
                List(100 * 100) { pixels[it % 100, it / 100] }
            } finally {
                scene.close()
            }
        }
        assertEquals(MascotMood.entries.size, drawings.distinct().size)
    }
}
