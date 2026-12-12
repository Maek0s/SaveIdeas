package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.filterIdeas
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class NotebookTest {
    @Test
    fun savesEditsAndSearchesIdeasAcrossRepositoryInstances() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 10L }
        val original = notebook.save(IdeaDraft(" Luz de otoño ", "Ideas para un vídeo", " Guion , guión, Cine "), null).single()
        notebook.toggleFavorite(original.id)
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 20L }
        val updated = reopened.save(IdeaDraft("Luz de otoño", "Prueba de vídeo", "Guion, Cine"), original.id).single()
        assertEquals(10L, updated.createdAt)
        assertEquals(20L, updated.updatedAt)
        assertEquals(listOf("Guion", "Cine"), original.tags)
        assertEquals(listOf(updated), filterIdeas(reopened.list(), "vídeo GUION", favoritesOnly = true))
        reopened.delete(original.id)
        assertTrue(notebook.list().isEmpty())
    }

    @Test
    fun serializesConcurrentWrites() = runTest {
        val notebook = IdeaNotebook(JsonIdeaRepository("/notebook".toPath(), FakeFileSystem()))
        val writes = (1..12).map { number -> async { notebook.save(IdeaDraft("Idea $number", "", ""), null) } }
        writes.awaitAll()
        assertEquals(12, notebook.list().size)
    }

    @Test
    fun doesNotOverwriteAnUnsupportedNotebook() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val file = directory / "notebook.json"
        val original = """{"schema":2,"ideas":[]}"""
        disk.createDirectories(directory)
        disk.write(file) { writeUtf8(original) }
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk))
        assertFailsWith<IllegalStateException> { notebook.save(IdeaDraft("Nueva idea", "", ""), null) }
        assertEquals(original, disk.read(file) { readUtf8() })
    }
}
