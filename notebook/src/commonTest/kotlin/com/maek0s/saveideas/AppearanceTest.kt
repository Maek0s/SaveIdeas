package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Appearance
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class AppearanceTest {
    private val disk = FakeFileSystem()
    private val directory = "/notebook".toPath()
    private fun notebook() = IdeaNotebook(JsonIdeaRepository(directory, disk))
    private fun stored() = disk.read(directory / "notebook.json") { readUtf8() }

    @Test
    fun theChosenAppearanceIsKept() = runTest {
        notebook().setAppearance(Appearance.Light)
        assertEquals(Appearance.Light, notebook().load().settings.appearance)
        assertTrue("\"schema\":7" in stored())
    }

    @Test
    fun earlierVersionsCanOpenANotebookThatFollowsTheSystem() = runTest {
        assertEquals(Appearance.System, notebook().load().settings.appearance)
        notebook().setAppearance(Appearance.Dark)
        notebook().setAppearance(Appearance.System)
        assertTrue("\"schema\":5" in stored())
        assertFalse("appearance" in stored())
    }
}
