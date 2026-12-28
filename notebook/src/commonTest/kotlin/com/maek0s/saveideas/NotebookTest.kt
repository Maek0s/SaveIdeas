package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.domain.PROJECT_NAME_LIMIT
import com.maek0s.saveideas.domain.suggestedProjectName
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.InvalidCategoryName
import com.maek0s.saveideas.domain.InvalidProjectName
import com.maek0s.saveideas.domain.ProjectFilter
import com.maek0s.saveideas.domain.ProjectStyle
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.application.deliverReminders
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import com.maek0s.saveideas.domain.asDraft
import com.maek0s.saveideas.domain.filterIdeas
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class NotebookTest {
    @Test
    fun savesEditsAndSearchesIdeasAcrossRepositoryInstances() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 10L }
        val original = notebook.save(IdeaDraft(" Luz de otoño ", "Ideas para un vídeo"), null).idea
        notebook.toggleFavorite(original.id)
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 20L }
        val updated = reopened.save(IdeaDraft("Luz de otoño", "Prueba de vídeo"), original.id).idea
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
        val original = """{"schema":11,"ideas":[]}"""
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
        ).idea
        val contents = IdeaNotebook(JsonIdeaRepository(directory, disk)).load()
        assertEquals("Producción audiovisual", film.name)
        assertEquals(listOf(film, writing), contents.categories)
        assertEquals(listOf(film.id, writing.id), contents.ideas.single().categoryIds)
        assertEquals(idea.createdAt, updated.createdAt)
        assertEquals(listOf("Cine"), contents.ideas.single().legacyTags)
        assertTrue(filterIdeas(contents.ideas, "Cine", favoritesOnly = false).isEmpty())
        assertEquals(listOf(updated), filterIdeas(contents.ideas, "video", favoritesOnly = true, categoryId = writing.id))
        assertTrue(filterIdeas(contents.ideas, "", favoritesOnly = false, categoryId = "other").isEmpty())

        val onlyFilm = notebook.save(IdeaDraft(idea.title, idea.details, listOf(film.id)), idea.id).idea
        assertEquals(listOf(film.id), onlyFilm.categoryIds)
        assertTrue(filterIdeas(notebook.load().ideas, "", favoritesOnly = false, categoryId = writing.id).isEmpty())
    }

    @Test
    fun rejectsDuplicateCategoryNames() = runTest {
        val notebook = IdeaNotebook(JsonIdeaRepository("/notebook".toPath(), FakeFileSystem()))
        val category = notebook.createCategory("Guión")
        assertFailsWith<InvalidCategoryName> { notebook.createCategory(" guion ") }
        assertFailsWith<InvalidCategoryName> { notebook.createCategory("  ") }
        assertEquals(listOf(category), notebook.load().categories)
    }

    @Test
    fun renamingKeepsAssignmentsAndDeletingOnlyRemovesTheSelectedCategory() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { 50L }
        val film = notebook.createCategory("Cine")
        val writing = notebook.createCategory("Guion")
        val first = notebook.save(IdeaDraft("Cortometraje", "Escena inicial", listOf(film.id, writing.id)), null).idea
        val second = notebook.save(IdeaDraft("Serie", "", listOf(film.id)), null).idea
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
        assertFailsWith<InvalidProjectName> { notebook.editProject(video.id, "App de recetas", ProjectStyle()) }

        val inApp = notebook.save(IdeaDraft("Pantalla de inicio", "", projectId = app.id), null).idea
        val loose = notebook.save(IdeaDraft("Suelta", ""), null).idea
        val moved = notebook.save(IdeaDraft("Suelta", "", projectId = video.id), loose.id).idea
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)).load()
        assertEquals(listOf(app, video), reopened.projects)
        assertEquals(listOf(inApp), filterIdeas(reopened.ideas, "", false, project = ProjectFilter.Only(app.id)))
        assertEquals(listOf(moved), filterIdeas(reopened.ideas, "", false, project = ProjectFilter.Only(video.id)))
        assertTrue(filterIdeas(reopened.ideas, "", false, project = ProjectFilter.Unassigned).isEmpty())

        notebook.editProject(app.id, "Recetario", ProjectStyle())
        notebook.deleteProject(video.id)
        val after = IdeaNotebook(JsonIdeaRepository(directory, disk)).load()
        assertEquals(listOf(app.copy(name = "Recetario")), after.projects)
        assertEquals(2, after.ideas.size)
        assertEquals(listOf(moved.copy(projectId = null)), filterIdeas(after.ideas, "", false, project = ProjectFilter.Unassigned))
    }

    @Test
    fun aProjectCanTakeItsNameFromTheTitle() {
        assertEquals("App de recetas", suggestedProjectName(" App de recetas "))
        assertEquals("", suggestedProjectName(""))
        assertEquals("Mejoras", suggestedProjectName("Mejoras 2#"))
        assertEquals("Mejoras", suggestedProjectName("Mejoras #2"))
        assertEquals("#3", suggestedProjectName("#3"))
        assertEquals("Una app para guardar las recetas de la familia", suggestedProjectName("Una app para guardar las recetas de la familia numerosa"))
        assertEquals(PROJECT_NAME_LIMIT, suggestedProjectName("a".repeat(140)).length)
    }

    @Test
    fun keepsRemindersAndTheDefaultDelayAndDoesNotRestoreADeliveredOne() = runTest {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        var clock = 1_000L
        val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }
        assertEquals(ReminderPreset.OneDay, notebook.load().settings.defaultReminder)
        val at = ReminderPreset.OneHour.from(clock)
        val idea = notebook.save(IdeaDraft("Llamar al estudio", "", remindAt = at), null).idea
        notebook.setDefaultReminder(ReminderPreset.ThreeHours)

        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk)) { clock }.load()
        assertEquals(at, reopened.ideas.single().remindAt)
        assertEquals(ReminderPreset.ThreeHours, reopened.settings.defaultReminder)

        // Still pending after its time (e.g. the app was closed): editing keeps it.
        clock = at + 10
        assertEquals(at, notebook.save(IdeaDraft("Llamar al estudio", "Mañana", remindAt = at), idea.id).idea.remindAt)
        // Once delivered, an editor that was open with the old time must not bring it back.
        notebook.completeReminders(listOf(idea.id))
        assertEquals(null, notebook.save(IdeaDraft("Llamar al estudio", "", remindAt = at), idea.id).idea.remindAt)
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
        val idea = notebook.save(IdeaDraft("Luz", "", remindAt = 100L), null).idea
        clock = 20L
        val completed = idea.copy(completion = IdeaCompletion(20L), remindAt = null)
        assertEquals(listOf(completed), notebook.complete(idea.id).ideas)
        assertEquals(listOf(completed), IdeaNotebook(JsonIdeaRepository(directory, disk)).load().ideas)

        clock = 30L
        // An editor opened before the idea was completed still holds the old reminder.
        val edited = notebook.save(IdeaDraft("Luz de otoño", "", remindAt = 100L), idea.id).idea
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
        val idea = notebook.save(IdeaDraft("Luz", "", remindAt = 100L), null).idea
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
        val idea = notebook.save(IdeaDraft("Luz", ""), null).idea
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
        val idea = notebook.save(IdeaDraft("Luz", ""), null).idea
        clock = 20L
        notebook.recordSubmission(idea.id, "https://claude.ai/code/session_1")
        val submission = IdeaSubmission("https://claude.ai/code/session_1", 20L)
        assertEquals(idea.copy(submission = submission), IdeaNotebook(JsonIdeaRepository(directory, disk)).load().ideas.single())
        clock = 30L
        val edited = notebook.save(IdeaDraft("Luz de otoño", ""), idea.id).idea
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
        val idea = notebook.save(IdeaDraft("Luz", ""), null).idea
        val other = notebook.save(IdeaDraft("Sombra", ""), null).idea
        clock = 20L
        notebook.setUnconfirmedSend(idea.id)
        val reopened = IdeaNotebook(JsonIdeaRepository(directory, disk))
        assertEquals(listOf(idea.copy(unconfirmedSendAt = 20L), other), reopened.load().ideas)

        clock = 30L
        assertEquals(20L, notebook.save(IdeaDraft("Luz de otoño", ""), idea.id).idea.unconfirmedSendAt)
        assertEquals(null, notebook.setUnconfirmedSend(idea.id, null).ideas.first().unconfirmedSendAt)
        notebook.setUnconfirmedSend(idea.id, 20L)
        val submitted = notebook.recordSubmission(idea.id, "https://claude.ai/code/session_1").ideas.first()
        assertEquals(null, submitted.unconfirmedSendAt)
        assertEquals(IdeaSubmission("https://claude.ai/code/session_1", 30L), submitted.submission)

        assertEquals(listOf(submitted, other), notebook.setUnconfirmedSend("missing").ideas)
    }

    @Test
    fun savingWithoutTheOpenedIdeaOverwritesTheStoredOne() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val idea = notebook.save(IdeaDraft("Luz", "", remindAt = 100L), null).idea
        notebook.editElsewhere(idea.id) { it.copy(title = "Luz remota", favorite = true) }

        clock = 20L
        val saved = notebook.save(IdeaDraft(" Luz de otoño ", "Detalle"), idea.id)
        val expected = idea.copy(title = "Luz de otoño", details = "Detalle", favorite = true, updatedAt = 20L, remindAt = null)
        assertEquals(expected, saved.idea)
        assertEquals(listOf(expected), saved.contents.ideas)
        assertFailsWith<IllegalStateException> { notebook.save(IdeaDraft("Luz", ""), "missing") }
    }

    @Test
    fun savingKeepsWhatChangedElsewhereInOtherFields() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val category = notebook.createCategory("Cine")
        val project = notebook.createProject("App")
        val opened = notebook.save(IdeaDraft("Luz", "Detalle"), null).idea
        val submission = IdeaSubmission("https://claude.ai/code/session_1", 15L)
        notebook.editElsewhere(opened.id) {
            it.copy(
                details = "Detalle remoto", favorite = true, categoryIds = listOf(category.id), projectId = project.id,
                remindAt = 500L, submission = submission,
            )
        }

        clock = 20L
        val saved = notebook.save(opened.asDraft().copy(title = "Luz de otoño"), opened.id, opened)
        val expected = opened.copy(
            title = "Luz de otoño", details = "Detalle remoto", favorite = true, categoryIds = listOf(category.id),
            projectId = project.id, remindAt = 500L, submission = submission, updatedAt = 20L,
        )
        assertEquals(expected, saved.idea)
        assertEquals(listOf(expected), saved.contents.ideas)
    }

    @Test
    fun savingATextThatAlsoChangedElsewhereMakesACopy() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val category = notebook.createCategory("Cine")
        val opened = notebook.save(IdeaDraft("Luz", "Detalle"), null).idea
        val remote = notebook.editElsewhere(opened.id) {
            it.copy(
                details = "Detalle remoto", favorite = true, unconfirmedSendAt = 12L, completion = IdeaCompletion(15L),
                updatedAt = 15L,
            )
        }

        clock = 20L
        val saved = notebook.save(IdeaDraft("Luz", "Detalle propio"), opened.id, opened)
        val copy = Idea(saved.idea.id, "Luz (copia)", "Detalle propio", favorite = false, createdAt = 20L, updatedAt = 20L)
        assertEquals(listOf(remote, copy), saved.contents.ideas)
        assertEquals(saved.contents, notebook.load())
        assertTrue(copy.id != opened.id)

        // The editor goes on with the copy: saving again does not make another one.
        clock = 30L
        val again = notebook.save(IdeaDraft("Luz (copia)", "Más detalle", listOf(category.id)), copy.id, saved.idea)
        val edited = copy.copy(details = "Más detalle", categoryIds = listOf(category.id), updatedAt = 30L)
        assertEquals(listOf(remote, edited), again.contents.ideas)
    }

    @Test
    fun aCopyDoesNotLoseTheOtherChangesOfTheEditor() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val category = notebook.createCategory("Cine")
        val opened = notebook.save(IdeaDraft("Luz", ""), null).idea
        val remote = notebook.editElsewhere(opened.id) { it.copy(title = "Luz remota") }

        clock = 20L
        val saved = notebook.save(IdeaDraft("Luz propia", "", listOf(category.id), remindAt = 500L), opened.id, opened)
        assertEquals(
            listOf(
                remote.copy(categoryIds = listOf(category.id), remindAt = 500L, updatedAt = 20L),
                Idea(saved.idea.id, "Luz propia (copia)", "", false, 20L, 20L, categoryIds = listOf(category.id)),
            ),
            saved.contents.ideas,
        )
    }

    @Test
    fun savingAnUntouchedTextKeepsTheOneWrittenElsewhere() = runTest {
        // Text stored by an old version may have spaces around; the draft trims them and that is not an edit.
        for (title in listOf("Luz", " Luz ")) {
            val notebook = IdeaNotebook(MemoryRepository()) { 10L }
            val id = notebook.save(IdeaDraft("Luz", ""), null).idea.id
            val opened = notebook.editElsewhere(id) { it.copy(title = title) }
            notebook.editElsewhere(id) { it.copy(title = "Luz remota", details = "Detalle remoto") }

            val saved = notebook.save(opened.asDraft(), id, opened)
            assertEquals("Luz remota" to "Detalle remoto", saved.idea.title to saved.idea.details)
            assertEquals(listOf(saved.idea), saved.contents.ideas)
        }
    }

    @Test
    fun trimmingElsewhereIsNotAConflict() = runTest {
        val notebook = IdeaNotebook(MemoryRepository()) { 10L }
        val id = notebook.save(IdeaDraft("Luz", ""), null).idea.id
        val opened = notebook.editElsewhere(id) { it.copy(title = " Luz ") }
        notebook.editElsewhere(id) { it.copy(title = "Luz") }

        val saved = notebook.save(IdeaDraft("Luz de otoño", ""), id, opened)
        assertEquals("Luz de otoño", saved.contents.ideas.single().title)
    }

    @Test
    fun theOtherDeviceWinsWhenBothChangedTheSameCategoriesProjectOrReminder() = runTest {
        val notebook = IdeaNotebook(MemoryRepository()) { 10L }
        val (first, second) = listOf("Cine", "Guion").map { notebook.createCategory(it).id }
        val (app, video) = listOf("App", "Vídeo").map { notebook.createProject(it).id }
        val opened = notebook.save(IdeaDraft("Luz", ""), null).idea
        val remote = notebook.editElsewhere(opened.id) {
            it.copy(categoryIds = listOf(first), projectId = app, remindAt = 500L)
        }
        val saved = notebook.save(IdeaDraft("Luz", "", listOf(second), video, remindAt = 900L), opened.id, opened)
        assertEquals(remote, saved.contents.ideas.single())
    }

    @Test
    fun aReminderThatFiredWithTheEditorOpenCanBeSetAgain() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val opened = notebook.save(IdeaDraft("Luz", "", remindAt = 100L), null).idea
        clock = 200L
        // Still pending: it has not been delivered yet.
        assertEquals(100L, notebook.save(opened.asDraft(), opened.id, opened).idea.remindAt)
        notebook.completeReminders(listOf(opened.id))
        assertNull(notebook.save(opened.asDraft(), opened.id, opened).idea.remindAt)
        assertEquals(500L, notebook.save(opened.asDraft().copy(remindAt = 500L), opened.id, opened).idea.remindAt)
    }

    @Test
    fun savingAnIdeaDeletedElsewhereBringsItBack() = runTest {
        var clock = 10L
        val notebook = IdeaNotebook(MemoryRepository()) { clock }
        val category = notebook.createCategory("Cine")
        val project = notebook.createProject("App")
        val created = notebook.save(IdeaDraft("Luz", "", listOf(category.id), project.id, remindAt = 100L), null).idea
        notebook.recordSubmission(created.id, "https://claude.ai/code/session_1")
        val opened = notebook.toggleFavorite(created.id).ideas.single()
        notebook.applySync { NotebookContents() }

        clock = 20L
        assertFailsWith<IllegalStateException> { notebook.save(IdeaDraft("Luz", ""), opened.id) }
        val saved = notebook.save(opened.asDraft().copy(title = "Luz de otoño"), opened.id, opened)
        val expected = opened.copy(title = "Luz de otoño", categoryIds = emptyList(), projectId = null, updatedAt = 20L)
        assertEquals(expected, saved.idea)
        assertEquals(listOf(expected), saved.contents.ideas)

        // Its reminder may have fired before the idea was deleted.
        notebook.delete(opened.id)
        clock = 200L
        assertNull(notebook.save(opened.asDraft(), opened.id, opened).idea.remindAt)

        val completed = opened.copy(completion = IdeaCompletion(150L), remindAt = null)
        notebook.delete(opened.id)
        assertEquals(IdeaCompletion(150L), notebook.save(completed.asDraft(), completed.id, completed).idea.completion)
    }

    @Test
    fun savesWithoutTheCategoriesAndProjectsThatNoLongerExist() = runTest {
        val notebook = IdeaNotebook(MemoryRepository()) { 10L }
        val (film, writing, video) = listOf("Cine", "Guion", "Vídeo").map { notebook.createCategory(it).id }
        val (app, web) = listOf("App", "Web").map { notebook.createProject(it).id }
        val opened = notebook.save(IdeaDraft("Luz", "", listOf(film, writing), app), null).idea
        assertEquals(listOf(film, writing) to app, opened.categoryIds to opened.projectId)
        notebook.deleteCategory(film)
        notebook.deleteProject(app)

        val untouched = notebook.save(opened.asDraft(), opened.id, opened).idea
        assertEquals(listOf(writing) to null, untouched.categoryIds to untouched.projectId)
        // Losing a deleted one is not a change made elsewhere, so what the user chose is kept.
        val edited = notebook.save(IdeaDraft("Luz", "", listOf(film, writing, video), web), opened.id, opened).idea
        assertEquals(listOf(writing, video) to web, edited.categoryIds to edited.projectId)

        val added = notebook.save(IdeaDraft("Otra", "", listOf(film, video), app), null).idea
        assertEquals(listOf(video) to null, added.categoryIds to added.projectId)
    }

    @Test
    fun synchronizingWithoutChangesWritesNothing() = runTest {
        val memory = MemoryRepository()
        var writes = 0
        val repository = object : IdeaRepository by memory {
            override suspend fun replace(contents: NotebookContents) { writes++; memory.replace(contents) }
        }
        IdeaNotebook(memory).save(IdeaDraft("Luz", ""), null)
        val stored = memory.load()

        // The app may synchronize before the screen has loaded the notebook.
        val notebook = IdeaNotebook(repository)
        assertEquals(stored, notebook.applySync { it.copy(ideas = it.ideas.toList()) })
        assertEquals(0, writes)
        assertEquals(stored, notebook.contents.value)

        val changed = notebook.applySync { contents -> contents.copy(ideas = contents.ideas.map { it.copy(favorite = true) }) }
        assertEquals(1, writes)
        assertTrue(changed.ideas.single().favorite)
        assertEquals(changed, notebook.contents.value)
        assertEquals(changed, notebook.load())
    }

    @Test
    fun synchronizingShowsAWriteThatWasCancelledOnceItWasDone() = runTest {
        val memory = MemoryRepository()
        val repository = object : IdeaRepository by memory {
            override suspend fun replace(contents: NotebookContents) { memory.replace(contents); delay(1_000) }
        }
        val notebook = IdeaNotebook(repository) { 10L }
        notebook.load()
        val saving = launch { notebook.save(IdeaDraft("Luz", ""), null) }
        runCurrent()
        saving.cancelAndJoin()
        assertEquals(NotebookContents(), notebook.contents.value)

        notebook.applySync { it }
        assertEquals(listOf("Luz"), notebook.contents.value?.ideas?.map(Idea::title))
    }

    @Test
    fun synchronizingWaitsForASaveInProgress() = runTest {
        val memory = MemoryRepository()
        val repository = object : IdeaRepository by memory {
            override suspend fun replace(contents: NotebookContents) { delay(1_000); memory.replace(contents) }
        }
        val notebook = IdeaNotebook(repository) { 10L }
        val saving = async { notebook.save(IdeaDraft("Luz", ""), null) }
        val remote = Idea("remota", "Remota", "", favorite = false, createdAt = 1L, updatedAt = 1L)
        val synchronizing = async { notebook.applySync { it.copy(ideas = it.ideas + remote) } }
        assertEquals(listOf(saving.await().idea, remote), synchronizing.await().ideas)
        assertEquals(synchronizing.await(), memory.load())
    }
}

/** A change of one idea that arrives from another device; returns the idea as it is left. */
private suspend fun IdeaNotebook.editElsewhere(id: String, change: (Idea) -> Idea): Idea =
    applySync { contents -> contents.copy(ideas = contents.ideas.map { if (it.id == id) change(it) else it }) }
        .ideas.first { it.id == id }

/** Repository without I/O dispatching, so virtual time in runTest controls everything. */
internal class MemoryRepository(private var stored: NotebookContents = NotebookContents()) : IdeaRepository {
    override suspend fun load() = stored
    override suspend fun replace(contents: NotebookContents) { stored = contents }
}
