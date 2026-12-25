package com.maek0s.saveideas.sync

import com.maek0s.saveideas.application.sync.SyncState
import com.maek0s.saveideas.application.sync.pendingChanges
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.infrastructure.JsonSyncStore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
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
}
