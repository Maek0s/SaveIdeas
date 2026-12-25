package com.maek0s.saveideas.sync

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.infrastructure.JsonRemovalLog
import com.maek0s.saveideas.infrastructure.JsonSyncStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

/** Only what the user deletes is deleted in other devices, with the files of the app. */
class RemovalTest {
    private val server = MemorySyncServer()

    private inner class Device(private val test: TestScope) {
        val disk = FakeFileSystem()
        val directory = "/notebook".toPath()
        val file = directory / "notebook.json"
        val backup = directory / "notebook-before-sync.json"
        val log = directory / "removed-items.json"
        private val repository = JsonIdeaRepository(directory, disk)
        val notebook = IdeaNotebook(repository, JsonRemovalLog(directory, disk))
        var requests = 0

        suspend fun titles() = repository.load().ideas.map(Idea::title).toSet()
        suspend fun write(title: String) = notebook.save(IdeaDraft(title, ""), null).idea

        /** Opens the app, waits until it has synchronized and closes it; [meanwhile] runs during its first request. */
        suspend fun synchronize(meanwhile: suspend () -> Unit = {}) {
            val app = test.backgroundScope + Job(test.backgroundScope.coroutineContext.job)
            val account = MemoryAccount()
            val connection = MemoryConnection(server, account) { 0 }
            connection.after = {
                connection.after = {}
                meanwhile()
            }
            val notebook = IdeaNotebook(repository, JsonRemovalLog(directory, disk))
            val sync = NotebookSync(notebook, connection, account, JsonSyncStore(directory, disk), app) { 5 }
            sync.setVisible(true)
            sync.status.first { it == SyncStatus.Ready(5) }
            app.coroutineContext.job.cancelAndJoin()
            requests = connection.requests.size
        }
    }

    private fun serverTitles() = server.live().map { it.data!!.getValue("title").toString().trim('"') }.toSet()

    private suspend fun assertEverywhere(titles: Set<String>, vararg devices: Device) {
        repeat(2) { devices.forEach { it.synchronize() } }
        devices.forEach { assertEquals(titles, it.titles()) }
        assertEquals(titles, serverTitles())
        // Nothing is left to say, nor does any device start again each time.
        devices.forEach { assertEquals(1, it.requests) }
    }

    private suspend fun TestScope.computerWithThreeIdeas() = Device(this).also { computer ->
        listOf("Uno", "Dos", "Tres").forEach { computer.write(it) }
        computer.synchronize()
    }

    @Test
    fun restoringTheBackupDeletesNothingElsewhere() = runTest {
        val computer = computerWithThreeIdeas()
        val phone = Device(this)
        phone.write("Móvil")
        phone.synchronize()
        assertEquals(4, phone.titles().size)

        phone.disk.copy(phone.backup, phone.file)
        assertEquals(setOf("Móvil"), phone.titles())
        val backup = phone.disk.read(phone.backup) { readUtf8() }
        phone.synchronize()
        assertEquals(backup, phone.disk.read(phone.backup) { readUtf8() })
        assertEverywhere(setOf("Uno", "Dos", "Tres", "Móvil"), phone, computer)
    }

    @Test
    fun aNotebookLostDuringARequestDeletesNothingElsewhere() = runTest {
        val computer = computerWithThreeIdeas()
        val phone = Device(this)
        phone.synchronize()
        phone.synchronize {
            phone.disk.delete(phone.file)
            phone.write("Nueva")
        }
        assertEverywhere(setOf("Uno", "Dos", "Tres", "Nueva"), phone, computer)
    }

    @Test
    fun aLostNotebookComesBackEvenIfAnIdeaIsWrittenFirst() = runTest {
        val computer = computerWithThreeIdeas()
        computer.disk.delete(computer.file)
        computer.synchronize()
        assertEquals(setOf("Uno", "Dos", "Tres"), computer.titles())

        computer.disk.delete(computer.file)
        computer.write("Nueva")
        assertEverywhere(setOf("Uno", "Dos", "Tres", "Nueva"), computer)
        // The copy from before the first synchronization is still there.
        assertTrue("Uno" in computer.disk.read(computer.backup) { readUtf8() })
    }

    @Test
    fun aNotebookLostWhileItsIdeasGoUpGetsThemBack() = runTest {
        val phone = Device(this)
        phone.write("Uno")
        phone.synchronize {
            phone.disk.delete(phone.file)
            phone.write("Nueva")
        }
        assertEverywhere(setOf("Uno", "Nueva"), phone)
    }

    @Test
    fun aDeletionUndoneByAnEditorDoesNotCountLater() = runTest {
        val computer = Device(this)
        computer.write("Uno")
        val older = computer.disk.read(computer.file) { readUtf8() }
        val opened = computer.write("Dos")
        computer.synchronize()
        computer.notebook.delete(opened.id)
        computer.notebook.save(IdeaDraft("Dos", "Más"), opened.id, opened)

        computer.disk.write(computer.file) { writeUtf8(older) }
        assertEverywhere(setOf("Uno", "Dos"), computer)
    }

    @Test
    fun aNotebookLostDuringARequestComesBackInTheSameAttempt() = runTest {
        val computer = computerWithThreeIdeas()
        computer.synchronize { computer.disk.delete(computer.file) }
        assertEquals(setOf("Uno", "Dos", "Tres"), computer.titles())
    }

    @Test
    fun aDeletionSurvivesClosingTheApp() = runTest {
        val computer = computerWithThreeIdeas()
        val phone = Device(this)
        phone.synchronize()
        phone.notebook.run { delete(load().ideas.first { it.title == "Dos" }.id) }
        assertTrue(phone.disk.exists(phone.log))
        assertEverywhere(setOf("Uno", "Tres"), phone, computer)
        assertEquals("[]", phone.disk.read(phone.log) { readUtf8() })
    }

    @Test
    fun aLogThatCannotBeUsedBringsTheIdeasBack() = runTest {
        val computer = computerWithThreeIdeas()
        // Neither read nor replaced: something else is in its place.
        computer.disk.createDirectories(computer.log / "other")
        computer.notebook.run { delete(load().ideas.first().id) }
        assertEquals(2, computer.titles().size)
        computer.write("Nueva")
        assertEverywhere(setOf("Uno", "Dos", "Tres", "Nueva"), computer)
    }

    @Test
    fun aDamagedLogBringsTheIdeasBackAndIsReplaced() = runTest {
        val computer = computerWithThreeIdeas()
        computer.notebook.run { delete(load().ideas.first().id) }
        computer.disk.write(computer.log) { writeUtf8("[{\"kind\":") }
        computer.synchronize()
        assertEquals(3, computer.titles().size)

        computer.disk.write(computer.log) { writeUtf8("[{\"kind\":") }
        computer.notebook.run { delete(load().ideas.first { it.title == "Uno" }.id) }
        assertEverywhere(setOf("Dos", "Tres"), computer)
    }

    @Test
    fun withoutSynchronizationNothingIsLogged() = runTest {
        val phone = Device(this)
        val notebook = IdeaNotebook(JsonIdeaRepository(phone.directory, phone.disk))
        notebook.delete(notebook.save(IdeaDraft("Idea", ""), null).idea.id)
        assertFalse(phone.disk.exists(phone.log))
    }
}
