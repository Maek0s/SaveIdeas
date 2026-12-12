package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.InvalidCategoryName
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
        val original = notebook.save(IdeaDraft(" Luz de otoño ", "Ideas para un vídeo"), null).single()
        notebook.toggleFavorite(original.id)
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 20L }
        val updated = reopened.save(IdeaDraft("Luz de otoño", "Prueba de vídeo"), original.id).single()
        assertEquals(listOf(updated), reopened.contents.value?.ideas)
        assertEquals(10L, updated.createdAt)
        assertEquals(20L, updated.updatedAt)
        assertEquals(listOf(updated), filterIdeas(reopened.load().ideas, "video LUZ", favoritesOnly = true))
        reopened.delete(original.id)
        assertTrue(notebook.load().ideas.isEmpty())
    }

    @Test
    fun serializesConcurrentWrites() = runTest {
        val notebook = IdeaNotebook(JsonIdeaRepository("/notebook".toPath(), FakeFileSystem()))
        val writes = (1..12).map { number -> async { notebook.save(IdeaDraft("Idea $number", ""), null) } }
        writes.awaitAll()
        assertEquals(12, notebook.load().ideas.size)
    }

    @Test
    fun doesNotOverwriteAnUnsupportedNotebook() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val file = directory / "notebook.json"
        val original = """{"schema":3,"ideas":[]}"""
        disk.createDirectories(directory)
        disk.write(file) { writeUtf8(original) }
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk))
        assertFailsWith<IllegalStateException> { notebook.save(IdeaDraft("Nueva idea", ""), null) }
        assertEquals(null, notebook.contents.value)
        assertEquals(original, disk.read(file) { readUtf8() })
    }

    @Test
    fun keepsLegacyIdeasWhenAddingMultipleCategoriesAndFilteringAfterReopen() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val file = directory / "notebook.json"
        val legacy = """{"schema":1,"ideas":[{"id":"legacy","title":"Luz de otoño","details":"Vídeo","tags":["Cine"],"favorite":true,"createdAt":10,"updatedAt":20}]}"""
        disk.createDirectories(directory)
        disk.write(file) { writeUtf8(legacy) }
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 30L }
        val idea = notebook.load().ideas.single()
        assertTrue(idea.categoryIds.isEmpty())
        assertEquals(legacy, disk.read(file) { readUtf8() })

        val film = notebook.createCategory("  Producción  audiovisual ")
        val writing = notebook.createCategory("Guion")
        val updated = notebook.save(
            IdeaDraft(idea.title, idea.details, listOf(film.id, writing.id, film.id)), idea.id,
        ).single()
        val contents = IdeaNotebook(JsonIdeaRepository(directory, disk)).load()
        assertEquals("Producción audiovisual", film.name)
        assertEquals(listOf(film, writing), contents.categories)
        assertEquals(listOf(film.id, writing.id), contents.ideas.single().categoryIds)
        assertEquals(idea.createdAt, updated.createdAt)
        assertEquals(listOf("Cine"), contents.ideas.single().legacyTags)
        assertTrue(filterIdeas(contents.ideas, "Cine", favoritesOnly = false).isEmpty())
        assertEquals(listOf(updated), filterIdeas(contents.ideas, "video", favoritesOnly = true, categoryId = writing.id))
        assertTrue(filterIdeas(contents.ideas, "", favoritesOnly = false, categoryId = "other").isEmpty())

        val onlyFilm = notebook.save(IdeaDraft(idea.title, idea.details, listOf(film.id)), idea.id).single()
        assertEquals(listOf(film.id), onlyFilm.categoryIds)
        assertTrue(filterIdeas(notebook.load().ideas, "", favoritesOnly = false, categoryId = writing.id).isEmpty())
    }

    @Test
    fun rejectsDuplicateCategoryNamesAndUnknownAssignments() = runTest {
        val notebook = IdeaNotebook(JsonIdeaRepository("/notebook".toPath(), FakeFileSystem()))
        val category = notebook.createCategory("Guión")
        assertFailsWith<InvalidCategoryName> { notebook.createCategory(" guion ") }
        assertFailsWith<InvalidCategoryName> { notebook.createCategory("  ") }
        assertFailsWith<IllegalStateException> {
            notebook.save(IdeaDraft("Idea", "", listOf("missing")), null)
        }
        assertEquals(listOf(category), notebook.load().categories)
        assertTrue(notebook.load().ideas.isEmpty())
    }

    @Test
    fun renamingKeepsAssignmentsAndDeletingOnlyRemovesTheSelectedCategory() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 50L }
        val film = notebook.createCategory("Cine")
        val writing = notebook.createCategory("Guion")
        val first = notebook.save(IdeaDraft("Cortometraje", "Escena inicial", listOf(film.id, writing.id)), null).single()
        val second = notebook.save(IdeaDraft("Serie", "", listOf(film.id)), null).last()
        assertFailsWith<InvalidCategoryName> { notebook.renameCategory(film.id, " guión ") }

        val renamed = notebook.renameCategory(film.id, "Producción")
        assertEquals(film.copy(name = "Producción"), renamed.categories.first())
        assertEquals(listOf(first, second), renamed.ideas)

        notebook.deleteCategory(film.id)
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)).load()
        assertEquals(listOf(writing), reopened.categories)
        assertEquals(
            listOf(first.copy(categoryIds = listOf(writing.id)), second.copy(categoryIds = emptyList())),
            reopened.ideas,
        )
    }
}
