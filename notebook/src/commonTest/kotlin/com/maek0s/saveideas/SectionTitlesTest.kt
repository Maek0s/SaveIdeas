package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.InvalidName
import com.maek0s.saveideas.domain.withoutEmptySections
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class SectionTitlesTest {
    private val disk = FakeFileSystem()
    private val directory = "/notebook".toPath()
    private fun notebook() = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 10L }
    private fun stored() = disk.read(directory / "notebook.json") { readUtf8() }
    private suspend fun titles() = notebook().load().settings.sectionTitles

    @Test
    fun thereAreNoneUntilTheUserAddsThem() = runTest {
        notebook().save(IdeaDraft("Luz", ""), null)
        assertEquals(emptyList(), titles())
        // Earlier versions can still open the notebook.
        assertTrue(stored().startsWith("""{"schema":5,"""))
        assertFalse("sectionTitles" in stored())
    }

    @Test
    fun theyAreKeptRenamedAndRemoved() = runTest {
        notebook().addSectionTitle(" Concepto ")
        notebook().addSectionTitle("Riesgos")
        assertEquals(listOf("Concepto", "Riesgos"), titles())
        assertTrue(stored().startsWith("""{"schema":7,"""))
        notebook().renameSectionTitle("Concepto", "Idea base")
        assertEquals(listOf("Idea base", "Riesgos"), titles())
        notebook().removeSectionTitle("Idea base")
        notebook().removeSectionTitle("Riesgos")
        assertEquals(emptyList(), titles())
        assertTrue(stored().startsWith("""{"schema":5,"""))
    }

    @Test
    fun aRepeatedOrEmptyOneIsRejected() = runTest {
        notebook().addSectionTitle("Concepto")
        assertFailsWith<InvalidName> { notebook().addSectionTitle("concepto") }
        assertFailsWith<InvalidName> { notebook().addSectionTitle("  ") }
        assertEquals(listOf("Concepto"), titles())
    }

    @Test
    fun sectionsWithNothingWrittenAreNotSaved() {
        assertEquals("", withoutEmptySections("## \n"))
        assertEquals("Intro", withoutEmptySections("Intro\n\n## \n"))
        assertEquals("## Concepto\n", withoutEmptySections("## \n\n\n## Concepto\n"))
        assertEquals("## \nTexto", withoutEmptySections("## \nTexto"))
        // A text without them is left exactly as it is.
        assertEquals("a\n## b\nc", withoutEmptySections("a\n## b\nc"))
    }
}
