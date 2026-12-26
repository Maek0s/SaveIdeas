package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.InvalidCategoryName
import com.maek0s.saveideas.domain.InvalidProjectName
import com.maek0s.saveideas.domain.ProjectFilter
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.application.deliverReminders
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import com.maek0s.saveideas.domain.filterIdeas
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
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
        val original = """{"schema":7,"ideas":[]}"""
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

    @Test
    fun storesIdeasInsideProjectsAndKeepsThemWhenTheProjectIsDeleted() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 70L }
        val app = notebook.createProject("  App   de recetas ")
        val video = notebook.createProject("Vídeo")
        assertEquals("App de recetas", app.name)
        assertFailsWith<InvalidProjectName> { notebook.createProject("app de RECETAS") }
        assertFailsWith<InvalidProjectName> { notebook.renameProject(video.id, "App de recetas") }
        assertFailsWith<IllegalStateException> { notebook.save(IdeaDraft("Idea", "", projectId = "missing"), null) }

        val inApp = notebook.save(IdeaDraft("Pantalla de inicio", "", projectId = app.id), null).single()
        val loose = notebook.save(IdeaDraft("Suelta", ""), null).last()
        val moved = notebook.save(IdeaDraft("Suelta", "", projectId = video.id), loose.id).last()
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)).load()
        assertEquals(listOf(app, video), reopened.projects)
        assertEquals(listOf(inApp), filterIdeas(reopened.ideas, "", false, project = ProjectFilter.Only(app.id)))
        assertEquals(listOf(moved), filterIdeas(reopened.ideas, "", false, project = ProjectFilter.Only(video.id)))
        assertTrue(filterIdeas(reopened.ideas, "", false, project = ProjectFilter.Unassigned).isEmpty())

        notebook.renameProject(app.id, "Recetario")
        notebook.deleteProject(video.id)
        val after = IdeaNotebook(JsonIdeaRepository(directory, disk)).load()
        assertEquals(listOf(app.copy(name = "Recetario")), after.projects)
        assertEquals(2, after.ideas.size)
        assertEquals(listOf(moved.copy(projectId = null)), filterIdeas(after.ideas, "", false, project = ProjectFilter.Unassigned))
    }

    @Test
    fun keepsRemindersAndTheDefaultDelayAndDoesNotRestoreADeliveredOne() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        var clock = 1_000L
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }
        assertEquals(ReminderPreset.OneDay, notebook.load().settings.defaultReminder)
        val at = ReminderPreset.OneHour.from(clock)
        val idea = notebook.save(IdeaDraft("Llamar al estudio", "", remindAt = at), null).single()
        notebook.setDefaultReminder(ReminderPreset.ThreeHours)

        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }.load()
        assertEquals(at, reopened.ideas.single().remindAt)
        assertEquals(ReminderPreset.ThreeHours, reopened.settings.defaultReminder)

        // Still pending after its time (e.g. the app was closed): editing keeps it.
        clock = at + 10
        assertEquals(at, notebook.save(IdeaDraft("Llamar al estudio", "Mañana", remindAt = at), idea.id).single().remindAt)
        // Once delivered, an editor that was open with the old time must not bring it back.
        notebook.completeReminders(listOf(idea.id))
        assertEquals(null, notebook.save(IdeaDraft("Llamar al estudio", "", remindAt = at), idea.id).single().remindAt)
    }

    @Test
    fun deliversEachReminderOnceWhenItIsDue() = runTest {
        val notebook = IdeaNotebook(MemoryRepository()) { currentTime }
        notebook.save(IdeaDraft("Primera", "", remindAt = 5_000), null)
        notebook.save(IdeaDraft("Segunda", "", remindAt = 90_000), null)
        notebook.save(IdeaDraft("Sin aviso", ""), null)
        val delivered = mutableListOf<String>()
        val loop = launch { deliverReminders(notebook, now = { currentTime }) { delivered += it.title } }

        advanceTimeBy(4_000)
        assertTrue(delivered.isEmpty())
        advanceTimeBy(2_000)
        assertEquals(listOf("Primera"), delivered)
        advanceTimeBy(100_000)
        assertEquals(listOf("Primera", "Segunda"), delivered)
        assertTrue(notebook.load().ideas.all { it.remindAt == null })
        loop.cancel()
    }

    @Test
    fun opensEarlierFormatsAndRewritesThemAsFormatFive() = runTest {
        for (schema in 1..4) {
            val disk = FakeFileSystem()
            val directory = "/notebook".toPath()
            val file = directory / "notebook.json"
            disk.createDirectories(directory)
            disk.write(file) {
                writeUtf8("""{"schema":$schema,"ideas":[{"id":"a","title":"Luz","details":"","favorite":false,"createdAt":10,"updatedAt":20}]}""")
            }
            val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 30L }
            assertEquals(null, notebook.load().ideas.single().submission)
            assertEquals(null, notebook.load().ideas.single().unconfirmedSendAt)
            assertEquals(null, notebook.load().ideas.single().completion)
            assertEquals(null, notebook.load().ideas.single().reopenedAt)
            notebook.toggleFavorite("a")
            assertTrue(disk.read(file) { readUtf8() }.startsWith("""{"schema":5,"""))
            assertEquals("Luz", notebook.load().ideas.single().title)
        }
    }

    @Test
    fun completesAnIdeaAndRemovesItsReminder() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        var clock = 10L
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }
        val idea = notebook.save(IdeaDraft("Luz", "", remindAt = 100L), null).single()
        clock = 20L
        val completed = idea.copy(completion = IdeaCompletion(20L), remindAt = null)
        assertEquals(listOf(completed), notebook.complete(idea.id).ideas)
        assertEquals(listOf(completed), IdeaNotebook(JsonIdeaRepository(directory, disk)).load().ideas)

        clock = 30L
        // An editor opened before the idea was completed still holds the old reminder.
        val edited = notebook.save(IdeaDraft("Luz de otoño", "", remindAt = 100L), idea.id).single()
        assertEquals(IdeaCompletion(20L), edited.completion)
        assertNull(edited.remindAt)
        assertEquals(listOf(edited), IdeaNotebook(JsonIdeaRepository(directory, disk)).load().ideas)
    }

    @Test
    fun reopeningRemembersWhen() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        var clock = 10L
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }
        val idea = notebook.save(IdeaDraft("Luz", "", remindAt = 100L), null).single()
        clock = 20L
        notebook.complete(idea.id)
        clock = 30L
        val reopened = idea.copy(remindAt = null, reopenedAt = 30L)
        assertEquals(listOf(reopened), notebook.reopen(idea.id).ideas)
        clock = 40L
        assertEquals(listOf(reopened), notebook.reopen(idea.id).ideas)
        assertEquals(listOf(reopened), IdeaNotebook(JsonIdeaRepository(directory, disk)).load().ideas)
    }

    @Test
    fun completingTwiceKeepsTheFirstDate() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        clock = 20L
        notebook.complete(idea.id)
        clock = 30L
        assertEquals(IdeaCompletion(20L), notebook.complete(idea.id).ideas.single().completion)
    }

    @Test
    fun ignoresMissingIdeasWhenCompletingOrReopening() = runTest {
        val notebook = IdeaNotebook(MemoryRepository()) { 10L }
        notebook.save(IdeaDraft("Luz", ""), null)
        val before = notebook.load()
        assertEquals(before, notebook.complete("missing"))
        assertEquals(before, notebook.reopen("missing"))
    }

    @Test
    fun listsCompletedIdeasApart() {
        fun idea(id: String, updatedAt: Long, completedAt: Long? = null) = Idea(
            id = id, title = "Luz $id", details = "", favorite = false, createdAt = 1L, updatedAt = updatedAt,
            completion = completedAt?.let { IdeaCompletion(it) },
        )
        val open = idea("abierta", 10L)
        val first = idea("primera", 30L, completedAt = 40L)
        val last = idea("ultima", 20L, completedAt = 50L).copy(favorite = true, categoryIds = listOf("c"), projectId = "p")
        val ideas = listOf(open, first, last)

        assertEquals(listOf(open), filterIdeas(ideas, "", favoritesOnly = false))
        assertEquals(listOf(last, first), filterIdeas(ideas, "", favoritesOnly = false, completed = true))
        assertEquals(listOf(first), filterIdeas(ideas, "primera", favoritesOnly = false, completed = true))
        assertEquals(listOf(last), filterIdeas(ideas, "", favoritesOnly = true, completed = true))
        assertEquals(listOf(last), filterIdeas(ideas, "", favoritesOnly = false, categoryId = "c", completed = true))
        assertEquals(
            listOf(last),
            filterIdeas(ideas, "", favoritesOnly = false, project = ProjectFilter.Only("p"), completed = true),
        )
        assertEquals(
            listOf(first),
            filterIdeas(ideas, "", favoritesOnly = false, project = ProjectFilter.Unassigned, completed = true),
        )
    }

    @Test
    fun recordsASubmissionWithoutTouchingTheEditDateAndKeepsItAfterEditing() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        var clock = 10L
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        clock = 20L
        notebook.recordSubmission(idea.id, "https://claude.ai/code/session_1")
        val submission = IdeaSubmission("https://claude.ai/code/session_1", 20L)
        assertEquals(idea.copy(submission = submission), IdeaNotebook(JsonIdeaRepository(directory, disk)).load().ideas.single())
        clock = 30L
        val edited = notebook.save(IdeaDraft("Luz de otoño", ""), idea.id).single()
        assertEquals(submission, edited.submission)
        assertEquals(30L, edited.updatedAt)
        notebook.delete(idea.id)
        assertTrue(notebook.recordSubmission(idea.id, "https://claude.ai/code/session_2").ideas.isEmpty())
    }

    @Test
    fun remembersAnUnconfirmedSendUntilItsSubmissionIsRecorded() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        var clock = 10L
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }
        val idea = notebook.save(IdeaDraft("Luz", ""), null).single()
        val other = notebook.save(IdeaDraft("Sombra", ""), null).last()
        clock = 20L
        notebook.setUnconfirmedSend(idea.id)
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk))
        assertEquals(listOf(idea.copy(unconfirmedSendAt = 20L), other), reopened.load().ideas)

        clock = 30L
        assertEquals(20L, notebook.save(IdeaDraft("Luz de otoño", ""), idea.id).first().unconfirmedSendAt)
        assertEquals(null, notebook.setUnconfirmedSend(idea.id, null).ideas.first().unconfirmedSendAt)
        notebook.setUnconfirmedSend(idea.id, 20L)
        val submitted = notebook.recordSubmission(idea.id, "https://claude.ai/code/session_1").ideas.first()
        assertEquals(null, submitted.unconfirmedSendAt)
        assertEquals(IdeaSubmission("https://claude.ai/code/session_1", 30L), submitted.submission)

        assertEquals(listOf(submitted, other), notebook.setUnconfirmedSend("missing").ideas)
    }
}

/** Repository without I/O dispatching, so virtual time in runTest controls everything. */
internal class MemoryRepository : IdeaRepository {
    private var stored = NotebookContents()
    override suspend fun load() = stored
    override suspend fun replace(contents: NotebookContents) { stored = contents }
}
