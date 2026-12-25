package com.maek0s.saveideas.sync

import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SyncState
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.application.sync.pendingChanges
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.infrastructure.JsonSyncStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import okio.IOException
import okio.Path.Companion.toPath
import okio.fakefilesystem.FakeFileSystem

class JsonSyncStoreTest {
    private val disk = FakeFileSystem()
    private val directory = "/notebook".toPath()
    private val stateFile = directory / "sync.json"
    private val repository = JsonIdeaRepository(directory, disk)
    private val store = JsonSyncStore(directory, disk)
    private val contents = NotebookContents(listOf(Idea("1", "Idea", "Detalles", favorite = true, createdAt = 1, updatedAt = 2)))
    private val state = pendingChanges(contents, emptyMap()).single().let { item ->
        SyncState("ana", 7, known = listOf(item.copy(version = 7)), sent = listOf(item.copy(version = 7, data = null)))
    }

    @Test
    fun keepsTheState() = runTest {
        assertNull(store.load())
        repository.replace(contents)
        store.save(state)
        assertEquals(state, JsonSyncStore(directory, disk).load())
        store.save(state.copy(cursor = 8))
        assertEquals(8, store.load()?.cursor)
        assertEquals(setOf("notebook.json", "sync.json"), disk.list(directory).map { it.name }.toSet())
    }

    @Test
    fun aDamagedStateCountsAsNone() = runTest {
        repository.replace(contents)
        listOf("", "{\"account\":\"ana\",\"cur", "[]", "{}").forEach { damaged ->
            disk.write(stateFile) { writeUtf8(damaged) }
            assertNull(store.load(), damaged)
        }
        store.save(state)
        assertEquals(state, store.load())
    }

    @Test
    fun aStateThatCannotBeReadNowIsNotTakenForNone() = runTest {
        repository.replace(contents)
        disk.createDirectory(stateFile)
        assertFailsWith<IOException> { store.load() }
    }

    @Test
    fun theBackupCanBeUsedAsTheNotebook() = runTest {
        repository.replace(contents)
        store.backUp(contents)
        repository.replace(NotebookContents())
        disk.atomicMove(directory / "notebook-before-sync.json", directory / "notebook.json")
        assertEquals(contents, repository.load())
    }

    @Test
    fun theStateOfALostNotebookCountsAsNone() = runTest {
        repository.replace(contents)
        store.save(state)
        disk.delete(directory / "notebook.json")
        assertNull(store.load())

        // Nor does it come back with the next notebook, which would look like the same one with everything deleted.
        repository.replace(NotebookContents())
        assertNull(store.load())
    }

    @Test
    fun aLostNotebookComesBackFromTheServer() = runTest { lostNotebook(writeFirst = false) }

    @Test
    fun aLostNotebookComesBackEvenIfAnIdeaIsWrittenFirst() = runTest { lostNotebook(writeFirst = true) }

    private suspend fun TestScope.lostNotebook(writeFirst: Boolean) {
        val server = MemorySyncServer()
        repository.replace(contents)
        synchronize(server)
        assertEquals(1, server.live().size)

        disk.delete(directory / "notebook.json")
        val written = if (writeFirst) listOf(IdeaNotebook(repository).save(IdeaDraft("Nueva", ""), null).idea) else emptyList()
        synchronize(server)
        assertEquals((contents.ideas + written).toSet(), repository.load().ideas.toSet())
        assertEquals(1 + written.size, server.live().size)
    }

    /** Opens the app, waits until it has synchronized and closes it. */
    private suspend fun TestScope.synchronize(server: MemorySyncServer) {
        val app = backgroundScope + Job(backgroundScope.coroutineContext.job)
        val account = MemoryAccount()
        val sync = NotebookSync(IdeaNotebook(repository), MemoryConnection(server, account) { 0 }, account, store, app) { 5 }
        sync.setVisible(true)
        sync.status.first { it == SyncStatus.Ready(5) }
        app.coroutineContext.job.cancelAndJoin()
    }
}
