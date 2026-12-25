package com.maek0s.saveideas

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.application.runUnattended
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import okio.IOException
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class UnattendedReminderTest {
    @Test
    fun anUnreadableNotebookEndsQuietlyAndStaysIntact() = runTest {
        val directory = "/notebook".toPath()
        val file = directory / "notebook.json"
        for (unreadable in listOf("""{"schema":3,"ideas":[{"id":""", """{"schema":99,"ideas":[]}""")) {
            val disk = FakeFileSystem()
            disk.createDirectories(directory)
            disk.write(file) { writeUtf8(unreadable) }
            val notebook = IdeaNotebook(JsonIdeaRepository(directory, disk))
            var loaded = false
            runUnattended {
                notebook.load()
                loaded = true
            }
            assertEquals(false, loaded)
            // Nothing is published, so the existing alarms are not replaced by an empty list.
            assertEquals(null, notebook.contents.value)
            assertEquals(unreadable, disk.read(file) { readUtf8() })
        }
    }

    @Test
    fun aFailedSaveEndsQuietly() = runTest {
        val notebook = IdeaNotebook(object : IdeaRepository {
            override suspend fun load() = NotebookContents()
            override suspend fun replace(contents: NotebookContents) = throw IOException("Disco lleno")
        })
        runUnattended { notebook.completeReminders(listOf("a")) }
        assertEquals(null, notebook.contents.value)
    }

    @Test
    fun cancellationIsNotSwallowed() = runTest {
        assertFailsWith<CancellationException> { runUnattended { throw CancellationException("Cancelado") } }
    }
}
