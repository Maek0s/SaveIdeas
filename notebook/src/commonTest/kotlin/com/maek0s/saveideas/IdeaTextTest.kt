package com.maek0s.saveideas

import com.maek0s.saveideas.domain.IdeaSection
import com.maek0s.saveideas.domain.ListMarker
import com.maek0s.saveideas.domain.SectionedText
import com.maek0s.saveideas.domain.TextEdit
import com.maek0s.saveideas.domain.composeSections
import com.maek0s.saveideas.domain.continueList
import com.maek0s.saveideas.domain.parseSections
import com.maek0s.saveideas.domain.previewText
import com.maek0s.saveideas.domain.toggleMarker
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IdeaTextTest {
    @Test
    fun aPlainNoteHasNoSections() {
        for (text in listOf("", "Una nota", "Una nota\n\ncon párrafos\n", "#etiqueta", "##sin espacio")) {
            assertEquals(SectionedText(text, emptyList()), parseSections(text))
            assertEquals(text, composeSections(parseSections(text)))
        }
    }

    @Test
    fun readsTheSectionsOfAText() {
        assertEquals(
            SectionedText("Intro", listOf(IdeaSection("Concepto", "Un cuaderno"), IdeaSection("Stack tecnológico", ""))),
            parseSections("Intro\n\n## Concepto\nUn cuaderno\n\n## Stack tecnológico"),
        )
        // Written by hand, without the blank line.
        assertEquals(
            listOf(IdeaSection("A", "uno"), IdeaSection("B", "dos")),
            parseSections("## A\nuno\n## B\ndos").sections,
        )
    }

    @Test
    fun whatIsTypedInASectionSurvivesTheRoundTrip() {
        for (intro in listOf("", "intro", "intro\n", " ")) {
            for (body in listOf("", "cuerpo", "cuerpo\n", "\n", "a\n\nb ")) {
                for (title in listOf("", "Concepto", "Con espacio ")) {
                    val text = SectionedText(intro, listOf(IdeaSection(title, body), IdeaSection("Otra", body)))
                    assertEquals(text, parseSections(composeSections(text)), "$text")
                }
            }
        }
    }

    @Test
    fun anEmptyLastSectionSurvivesTheTrimOfSaving() {
        for (title in listOf("Concepto", "Stack")) {
            val saved = composeSections(SectionedText("", listOf(IdeaSection(title, "")))).trim()
            assertEquals(listOf(IdeaSection(title, "")), parseSections(saved).sections)
        }
    }

    @Test
    fun removingASectionKeepsItsText() {
        val text = SectionedText("intro", listOf(IdeaSection("A", "uno"), IdeaSection("B", "dos"), IdeaSection("C", "")))
        assertEquals(SectionedText("intro\n\nuno", text.sections.drop(1)), text.without(0))
        assertEquals(listOf(IdeaSection("A", "uno\n\ndos"), IdeaSection("C", "")), text.without(1).sections)
        assertEquals(text.sections.take(2), text.without(2).sections)
    }

    @Test
    fun marksAndUnmarksTheLineOfTheCursor() {
        assertEquals(TextEdit("uno\n• dos", 9), toggleMarker("uno\ndos", 7, ListMarker.Bullet))
        assertEquals(TextEdit("uno\ndos", 7), toggleMarker("uno\n• dos", 9, ListMarker.Bullet))
        assertEquals(TextEdit("☐ uno", 5), toggleMarker("• uno", 5, ListMarker.Checkbox))
        assertEquals(TextEdit("☑ uno", 5), toggleMarker("☐ uno", 5, ListMarker.Checkbox))
        assertEquals(TextEdit("uno", 3), toggleMarker("☑ uno", 5, ListMarker.Checkbox))
        assertEquals(TextEdit("• ", 2), toggleMarker("", 0, ListMarker.Bullet))
        // The cursor at the start of a marked line stays on that line.
        assertEquals(TextEdit("a\nb", 2), toggleMarker("a\n• b", 2, ListMarker.Bullet))
    }

    @Test
    fun enterContinuesAList() {
        assertEquals(TextEdit("• uno\n• ", 8), continueList("• uno", "• uno\n", 6))
        assertEquals(TextEdit("☑ uno\n☐ ", 8), continueList("☑ uno", "☑ uno\n", 6))
        // Splitting an item in the middle.
        assertEquals(TextEdit("• un\n• o", 7), continueList("• uno", "• un\no", 5))
        // Enter on an empty item ends the list.
        assertEquals(TextEdit("• uno\n", 6), continueList("• uno\n• ", "• uno\n• \n", 9))
    }

    @Test
    fun otherChangesAreLeftAsTyped() {
        assertNull(continueList("uno", "uno\n", 4))
        assertNull(continueList("• uno", "• unos", 6))
        assertNull(continueList("• uno", "• uno\n\n", 7))
        assertNull(continueList("", "• uno\n", 6))
        assertNull(continueList("• uno", "• uno\n", 0))
    }

    @Test
    fun theListShowsSectionsAsPlainText() {
        assertEquals("Una nota", previewText("Una nota"))
        assertEquals("Intro Concepto: Un cuaderno", previewText("Intro\n\n## Concepto\nUn cuaderno\n\n## Stack\n"))
        assertEquals("", previewText("## Concepto\n\n## Stack"))
    }
}
