package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.ProjectColor
import com.maek0s.saveideas.domain.ProjectIcon
import com.maek0s.saveideas.domain.ProjectStyle
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class ProjectStyleTest {
    private val disk = FakeFileSystem()
    private val directory = "/notebook".toPath()
    private val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 1L }

    private fun stored() = disk.read(directory / "notebook.json") { readUtf8() }

    @Test
    fun theIconAndTheColorAreStored() = runTest {
        val style = ProjectStyle(ProjectIcon.Calculator, ProjectColor.Teal)
        val project = notebook.createProject("Calculadora", style)
        assertEquals(style, project.style)
        assertEquals(listOf(project), IdeaNotebook(JsonIdeaRepository(directory, disk)).load().projects)
        assertTrue(stored().startsWith("""{"schema":10,"""))
        assertTrue(""""icon":"calculator","color":"teal"""" in stored())
    }

    @Test
    fun aProjectWithoutThemCanStillBeOpenedByEarlierVersions() = runTest {
        val project = notebook.createProject("App", ProjectStyle(ProjectIcon.Phone))
        notebook.editProject(project.id, "Web", ProjectStyle())
        assertTrue(stored().startsWith("""{"schema":5,"""))
        assertTrue("""{"id":"${project.id}","name":"Web"}""" in stored())
    }
}
