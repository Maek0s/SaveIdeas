package com.maek0s.saveideas.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class NotebookThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val (dark, light) = listOf(a.luminance(), b.luminance()).sorted()
        return (light + 0.05f) / (dark + 0.05f)
    }

    @Test
    fun everyTextCanBeReadOnItsBackground() {
        for ((name, colors) in mapOf("day" to Day, "night" to Night)) {
            val surfaces = listOf(colors.canvas, colors.panel, colors.well, colors.hover, colors.press)
            val pairs = surfaces.flatMap { listOf(colors.text to it, colors.secondary to it) } +
                listOf(colors.brand, colors.brandHover, colors.brandPress).map { colors.onBrand to it } +
                listOf(colors.brandText to colors.brandSubtle, colors.brandText to colors.panel) +
                listOf(colors.danger to colors.canvas, colors.danger to colors.panel, colors.danger to colors.dangerSurface) +
                (colors.inks + colors.development + colors.unfinished).map { it.text to it.surface }
            pairs.forEachIndexed { index, (text, surface) ->
                val ratio = contrast(text, surface)
                assertTrue(ratio >= 4.5f, "$name, pair $index: $ratio")
            }
        }
    }

    @Test
    fun projectsDoNotShareAColorWhileThereAreFree() {
        val ids = List(8) { "project-$it" }
        assertEquals(8, inkIndexes(ids, 8).values.toSet().size)
    }

    @Test
    fun projectsKeepTheirColorsInAnyOrder() {
        val ids = List(12) { "project-$it" }
        assertEquals(inkIndexes(ids, 8), inkIndexes(ids.reversed(), 8))
        assertTrue(inkIndexes(ids, 8).values.all { it in 0..7 })
    }
}
