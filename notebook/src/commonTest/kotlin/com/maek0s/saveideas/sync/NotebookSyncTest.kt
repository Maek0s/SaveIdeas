package com.maek0s.saveideas.sync

import com.maek0s.saveideas.MemoryRepository
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.application.IdeaRepository
import com.maek0s.saveideas.application.sync.NotebookSync
import com.maek0s.saveideas.application.sync.SessionExpired
import com.maek0s.saveideas.application.sync.SyncBatch
import com.maek0s.saveideas.application.sync.SyncItem
import com.maek0s.saveideas.application.sync.SyncKey
import com.maek0s.saveideas.application.sync.SyncKind
import com.maek0s.saveideas.application.sync.SyncStatus
import com.maek0s.saveideas.application.sync.SyncUser
import com.maek0s.saveideas.application.sync.UpdateRequired
import com.maek0s.saveideas.application.sync.pendingChanges
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaDraft
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.asDraft
import com.maek0s.saveideas.domain.dueReminders
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val MINUTE = 60_000L

@OptIn(ExperimentalCoroutinesApi::class)
class NotebookSyncTest {
    private class Repository(private val memory: IdeaRepository = MemoryRepository()) : IdeaRepository by memory {
        var unreadable = false
        var writing: suspend () -> Unit = {}
        override suspend fun replace(contents: NotebookContents) { writing(); memory.replace(contents) }
        override suspend fun load(): NotebookContents {
            check(!unreadable) { "Formato de cuaderno incompatible." }
            return memory.load()
        }
    }

    private class Device(private val test: TestScope, server: MemorySyncServer, user: String? = "ana") {
        val account = MemoryAccount(user)
        val connection = MemoryConnection(server, account) { test.currentTime }
        val requests get() = connection.requests
        val repository = Repository()
        val store = MemorySyncStore()
        val removals = MemoryRemovalLog()
        val deliveredElsewhere = mutableListOf<String>()
        val notebook = IdeaNotebook(repository, removals, { ideas -> deliveredElsewhere += ideas.map(Idea::id) }) { test.currentTime }
        val sync = NotebookSync(notebook, connection, account, store, test.backgroundScope) { test.currentTime }
        val status get() = sync.status.value

        suspend fun contents() = repository.load()
        suspend fun ideas() = contents().ideas
        suspend fun titles() = ideas().map(Idea::title)

        fun syncNow() {
            sync.syncNow()
            test.runCurrent()
        }

        suspend fun write(title: String, details: String = "") = notebook.save(IdeaDraft(title, details), null).idea

        /** Edits the idea as the editor does. */
        suspend fun edit(id: String, change: (IdeaDraft) -> IdeaDraft): Idea {
            test.advanceTimeBy(1)
            val opened = ideas().first { it.id == id }
            return notebook.save(change(opened.asDraft()), id, opened).idea
        }

        suspend fun rename(id: String, title: String) = edit(id) { it.copy(title = title) }

        /** The server works but its answer never arrives. */
        fun syncLosingTheAnswer() {
            connection.after = { error("connection lost") }
            syncNow()
            assertEquals(SyncStatus.Offline, status)
            connection.after = {}
        }

        /** The request does not reach the server. */
        fun syncOffline() {
            connection.before = { error("offline") }
            syncNow()
            assertEquals(SyncStatus.Offline, status)
            connection.before = {}
        }
    }

    private val server = MemorySyncServer()

    private fun TestScope.device(user: String? = "ana") = Device(this, server, user).also { runCurrent() }

    /** Two devices of the same account that hold the same ideas. */
    private suspend fun TestScope.devices(vararg titles: String): Pair<Device, Device> {
        val phone = device()
        titles.forEach { phone.write(it, "Detalles") }
        phone.syncNow()
        val computer = device()
        computer.syncNow()
        return phone to computer
    }

    private suspend fun assertSame(one: Device, other: Device) {
        fun NotebookContents.sorted() = Triple(ideas.sortedBy(Idea::id), categories.sortedBy { it.id }, projects.sortedBy { it.id })
        assertEquals(one.contents().sorted(), other.contents().sorted())
        assertTrue(listOf(one, other).all { pendingChanges(it.contents(), it.known()).isEmpty() })
    }

    private fun Device.known() = store.state?.known.orEmpty().associateBy(SyncItem::key)

    /** Synchronizes in turns until neither device has anything to send or receive. */
    private suspend fun settle(one: Device, other: Device) {
        repeat(3) { one.syncNow(); other.syncNow() }
        assertSame(one, other)
    }

    // What travels

    @Test
    fun ideaTravelsBothWays() = runTest {
        val phone = device()
        val computer = device()
        phone.write("Móvil")
        phone.syncNow()
        computer.write("PC")
        computer.syncNow()
        phone.syncNow()
        assertEquals(setOf("Móvil", "PC"), phone.titles().toSet())
        assertSame(phone, computer)
        assertEquals(SyncStatus.Ready(currentTime), phone.status)
    }

    @Test
    fun editCompletionAndDeletionTravel() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.rename(id, "Editada")
        settle(phone, computer)
        assertEquals(listOf("Editada"), computer.titles())

        computer.notebook.complete(id)
        settle(computer, phone)
        assertNotNull(phone.ideas().single().completion)

        phone.notebook.delete(id)
        settle(phone, computer)
        assertTrue(computer.ideas().isEmpty())
        assertTrue(server.live().isEmpty())
    }

    @Test
    fun offlineEditsOnBothSidesKeepTheOriginalAndACopy() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.rename(id, "Móvil")
        computer.rename(id, "PC")
        settle(phone, computer)
        assertEquals(setOf("Móvil", "PC (copia)"), phone.titles().toSet())
    }

    @Test
    fun manyChangesOnBothSidesEndTheSame() = runTest {
        val (phone, computer) = devices("Choque", "Borrada", "Enviada", "Con proyecto")
        val (conflict, deleted, sent, assigned) = phone.ideas().map(Idea::id)
        listOf(phone, computer).forEach { device ->
            val project = device.notebook.createProject("App").id
            val own = if (device == phone) assigned else sent
            device.edit(own) { it.copy(projectId = project) }
        }
        phone.rename(conflict, "Móvil")
        computer.rename(conflict, "PC")
        computer.notebook.delete(deleted)
        phone.notebook.recordSubmission(sent, "https://example.com/1")

        settle(phone, computer)
        val contents = computer.contents()
        assertEquals(setOf("Móvil", "PC (copia)", "Enviada", "Con proyecto"), contents.ideas.map(Idea::title).toSet())
        val project = contents.projects.single().id
        assertEquals(listOf(project, project), listOf(sent, assigned).map { id -> contents.ideas.first { it.id == id }.projectId })
        assertEquals("https://example.com/1", contents.ideas.first { it.id == sent }.submission?.conversationUrl)

        val asked = phone.requests.size
        phone.syncNow()
        assertEquals(asked + 1, phone.requests.size)
        assertTrue(phone.requests.last().changes.isEmpty())
    }

    @Test
    fun aPendingCopyStaysAloneWhenItsOriginalChangesAgain() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.rename(id, "Móvil")
        phone.syncNow()
        computer.rename(id, "PC")
        // The computer makes the copy but cannot send it before the original changes again.
        computer.connection.after = { computer.connection.before = { error("offline") } }
        computer.syncNow()
        assertEquals(setOf("Móvil", "PC (copia)"), computer.titles().toSet())
        phone.rename(id, "Móvil otra vez")
        phone.syncNow()
        computer.connection.after = {}
        computer.connection.before = {}

        settle(computer, phone)
        assertEquals(setOf("Móvil otra vez", "PC (copia)"), phone.titles().toSet())
    }

    /** The alarm of the device goes off. */
    private suspend fun Device.fireReminders(now: Long): List<String> =
        dueReminders(ideas(), now).map(Idea::id).also { if (it.isNotEmpty()) notebook.completeReminders(it) }

    @Test
    fun aReminderMovedOfflineSurvivesTheEarlierOneFiringElsewhere() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        val (first, moved) = 10 * MINUTE to 90 * MINUTE
        phone.edit(id) { it.copy(remindAt = first) }
        settle(phone, computer)
        computer.connection.before = { error("offline") }
        computer.edit(id) { it.copy(remindAt = moved) }
        advanceTimeBy(first)
        assertEquals(listOf(id), phone.fireReminders(currentTime))
        phone.syncNow()

        computer.connection.before = {}
        settle(computer, phone)
        assertEquals(listOf<Long?>(moved, moved), listOf(phone, computer).map { it.ideas().single().remindAt })
    }

    @Test
    fun aReminderThatFiredElsewhereDoesNotFireAgain() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(remindAt = 10 * MINUTE) }
        settle(phone, computer)
        advanceTimeBy(10 * MINUTE)
        assertEquals(listOf(id), phone.fireReminders(currentTime))
        phone.syncNow()
        settle(computer, phone)
        for (device in listOf(phone, computer)) {
            assertNull(device.ideas().single().remindAt)
            assertTrue(device.fireReminders(currentTime).isEmpty())
        }
    }

    @Test
    fun aReminderAnotherDeviceShowedFirstIsStillShownHereOnce() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(remindAt = 10 * MINUTE) }
        settle(phone, computer)
        // The alarm of the phone is late and the computer is opened before it goes off.
        advanceTimeBy(13 * MINUTE)
        assertEquals(listOf(id), computer.fireReminders(currentTime))

        settle(computer, phone)
        settle(computer, phone)

        assertEquals(listOf(id), phone.deliveredElsewhere)
        assertTrue(computer.deliveredElsewhere.isEmpty())
    }

    @Test
    fun aReminderBothDevicesShowedIsNotShownAgain() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(remindAt = 10 * MINUTE) }
        settle(phone, computer)
        advanceTimeBy(10 * MINUTE)
        phone.fireReminders(currentTime)
        computer.fireReminders(currentTime)

        settle(computer, phone)

        assertTrue(phone.deliveredElsewhere.isEmpty())
        assertTrue(computer.deliveredElsewhere.isEmpty())
    }

    @Test
    fun aReminderRemovedElsewhereBeforeItsTimeIsNotShown() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(remindAt = 10 * MINUTE) }
        settle(phone, computer)
        computer.edit(id) { it.copy(remindAt = null) }

        settle(computer, phone)

        assertNull(phone.ideas().single().remindAt)
        assertTrue(phone.deliveredElsewhere.isEmpty())
    }

    @Test
    fun aDueReminderOfAnIdeaCompletedElsewhereIsNotShown() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(remindAt = 10 * MINUTE) }
        settle(phone, computer)
        advanceTimeBy(13 * MINUTE)
        computer.notebook.complete(id)

        settle(computer, phone)

        assertTrue(phone.deliveredElsewhere.isEmpty())
    }

    @Test
    fun synchronizingWithNothingNewWritesNothing() = runTest {
        val (phone, computer) = devices("Idea")
        var writes = 0
        phone.store.saving = { writes++ }
        phone.repository.writing = { writes++ }
        val asked = phone.requests.size
        repeat(5) { phone.syncNow() }
        assertEquals(asked + 5, phone.requests.size)
        assertEquals(0, writes)

        computer.rename(computer.ideas().single().id, "Otra")
        computer.syncNow()
        phone.syncNow()
        assertEquals(listOf("Otra"), phone.titles())
        assertEquals(computer.store.state!!.cursor, phone.store.state!!.cursor)
    }

    // Lost answers, crashes and edits meanwhile

    @Test
    fun lostResponseThenMoreTyping() = runTest {
        val phone = device()
        val id = phone.write("A").id
        phone.syncLosingTheAnswer()
        phone.rename(id, "AB")
        phone.syncLosingTheAnswer()
        phone.rename(id, "ABC")
        // Either of the two texts sent could be the stored one.
        phone.syncNow()
        val computer = device()
        settle(phone, computer)
        assertEquals(listOf("ABC"), computer.titles())
        assertTrue(phone.store.state!!.sent.isEmpty())
    }

    @Test
    fun anUnansweredChangeIsRememberedOnce() = runTest {
        val phone = device()
        phone.write("A")
        repeat(3) { phone.syncOffline() }
        assertEquals(1, phone.store.state!!.sent.size)
    }

    @Test
    fun aChangeRevertedWhileItTravelsStaysReverted() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.rename(id, "Cambio")
        val answer = CompletableDeferred<Unit>()
        phone.connection.after = { answer.await() }
        phone.syncNow()
        phone.rename(id, "Idea")
        answer.complete(Unit)
        runCurrent()

        settle(phone, computer)
        assertEquals(listOf("Idea"), computer.titles())
    }

    @Test
    fun aChangeRevertedAfterALostResponseStaysReverted() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.notebook.toggleFavorite(id)
        phone.syncLosingTheAnswer()
        phone.notebook.toggleFavorite(id)
        // Exactly as it was before: nothing looks pending until the stored change comes back.
        phone.syncNow()
        settle(phone, computer)
        assertFalse(computer.ideas().single().favorite)
    }

    @Test
    fun lostResponseAndAnEditElsewhereLoseNoText() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.rename(id, "A")
        phone.syncLosingTheAnswer()
        phone.rename(id, "AB")
        computer.syncNow()
        computer.rename(id, "B")
        computer.syncNow()
        settle(phone, computer)
        assertEquals(setOf("B", "AB (copia)"), phone.titles().toSet())
    }

    @Test
    fun aRevertedTextIsNotLostWhenItIsEditedElsewhere() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(details = "") }
        phone.syncLosingTheAnswer()
        phone.edit(id) { it.copy(details = "Detalles") }
        computer.syncNow()
        computer.edit(id) { it.copy(details = "Otros") }
        computer.syncNow()
        settle(phone, computer)
        assertEquals(setOf("Otros", "Detalles"), phone.ideas().map(Idea::details).toSet())
    }

    @Test
    fun aRevertedTextWinsWhenOnlyOtherDataChangedElsewhere() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.rename(id, "Cambio")
        phone.syncLosingTheAnswer()
        phone.rename(id, "Idea")
        computer.syncNow()
        computer.notebook.toggleFavorite(id)
        computer.syncNow()
        settle(phone, computer)
        assertEquals("Idea" to true, computer.ideas().single().run { title to favorite })
    }

    @Test
    fun aFailedRequestDoesNotTurnDifferentChangesIntoACopy() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(details = "A") }
        phone.syncOffline()
        phone.edit(id) { it.copy(details = "AB") }
        computer.rename(id, "PC")
        computer.syncNow()
        settle(phone, computer)
        assertEquals("PC" to "AB", phone.ideas().single().run { title to details })
    }

    @Test
    fun anIdeaRestoredAfterItsDeletionWasSentStays() = runTest {
        val (phone, computer) = devices("Idea")
        val opened = phone.ideas().single()
        phone.notebook.delete(opened.id)
        phone.syncLosingTheAnswer()
        phone.notebook.applySync { it.copy(ideas = listOf(opened)) }
        settle(phone, computer)
        assertEquals(listOf(opened), computer.ideas())
    }

    @Test
    fun aTextPutBackElsewhereIsNotLostAfterALostResponse() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(details = "") }
        phone.syncLosingTheAnswer()
        computer.syncNow()
        computer.edit(id) { it.copy(details = "Detalles") }
        computer.syncNow()
        settle(phone, computer)
        assertEquals(setOf("Detalles", ""), phone.ideas().map(Idea::details).toSet())
    }

    @Test
    fun aTextWrittenAgainElsewhereIsNotLostWhenItIsRevertedHere() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        phone.edit(id) { it.copy(details = "Largos") }
        phone.syncLosingTheAnswer()
        phone.edit(id) { it.copy(details = "Detalles") }
        computer.syncNow()
        listOf("Otros", "Largos").forEach { details ->
            computer.edit(id) { it.copy(details = details) }
            computer.syncNow()
        }
        settle(phone, computer)
        assertEquals(setOf("Detalles", "Largos"), phone.ideas().map(Idea::details).toSet())
    }

    @Test
    fun anIdeaRestoredElsewhereAfterALostDeletionStays() = runTest {
        val (phone, computer) = devices("Idea")
        val original = phone.ideas().single()
        phone.notebook.delete(original.id)
        phone.syncLosingTheAnswer()
        computer.syncNow()
        assertTrue(computer.ideas().isEmpty())
        computer.notebook.applySync { it.copy(ideas = listOf(original)) }
        computer.syncNow()
        settle(phone, computer)
        assertEquals(listOf(original), phone.ideas())
    }

    @Test
    fun anIdeaEditedElsewhereAfterALostDeletionStays() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        computer.rename(id, "Editada")
        phone.notebook.delete(id)
        phone.syncLosingTheAnswer()
        computer.syncNow()
        settle(phone, computer)
        assertEquals(listOf("Editada"), phone.titles())
    }

    @Test
    fun aFailedDeletionIsStillADeletion() = runTest {
        val (phone, computer) = devices("Idea", "Otra")
        phone.notebook.delete(phone.ideas().first().id)
        phone.syncOffline()
        settle(phone, computer)
        assertEquals(listOf("Otra"), computer.titles())
    }

    @Test
    fun aDeletionMadeWhileTheAnswerArrivesIsNotForgotten() = runTest {
        val phone = device()
        val id = phone.write("Idea").id
        phone.connection.after = { phone.notebook.delete(id) }
        phone.syncNow()
        assertTrue(phone.ideas().isEmpty())
        assertTrue(server.live().isEmpty())
        assertTrue(phone.removals.removed.isEmpty())
    }

    @Test
    fun aRemovedItemThatExistsAgainLeavesTheLog() = runTest {
        val (phone, _) = devices("Idea")
        val idea = phone.ideas().single()
        phone.notebook.delete(idea.id)
        assertEquals(setOf(SyncKey(SyncKind.Idea, idea.id)), phone.removals.removed)
        phone.notebook.applySync { it.copy(ideas = listOf(idea)) }
        phone.syncNow()
        assertTrue(phone.removals.removed.isEmpty())
        assertEquals(1, server.live().size)
    }

    @Test
    fun aRemovalIsLoggedBeforeTheNotebookIsWritten() = runTest {
        val phone = device()
        val id = phone.write("Idea").id
        phone.repository.writing = { assertEquals(setOf(SyncKey(SyncKind.Idea, id)), phone.removals.removed) }
        phone.notebook.delete(id)
        assertTrue(phone.ideas().isEmpty())
    }

    @Test
    fun aRemovalThatWasNotWrittenIsForgotten() = runTest {
        val phone = device()
        val id = phone.write("Idea").id
        phone.repository.writing = { error("disk full") }
        assertEquals("disk full", assertFailsWith<IllegalStateException> { phone.notebook.delete(id) }.message)
        assertTrue(phone.removals.removed.isEmpty())

        phone.repository.writing = { awaitCancellation() }
        val deleting = launch { phone.notebook.delete(id) }
        runCurrent()
        assertEquals(1, phone.removals.removed.size)
        deleting.cancelAndJoin()
        assertTrue(phone.removals.removed.isEmpty())

        // The log failing as well does not hide the first error.
        phone.repository.writing = {
            phone.removals.failing = true
            error("disk full")
        }
        assertEquals("disk full", assertFailsWith<IllegalStateException> { phone.notebook.delete(id) }.message)
    }

    @Test
    fun aJoinedProjectThatCannotBeLoggedNeitherLoopsNorDeletes() = runTest {
        val phone = device()
        phone.notebook.applySync { it.copy(projects = listOf(IdeaProject("p2", "App"))) }
        phone.syncNow()
        val computer = device()
        computer.removals.failing = true
        computer.notebook.applySync { it.copy(projects = listOf(IdeaProject("p1", "App"))) }
        computer.syncNow()
        assertTrue(computer.status is SyncStatus.Ready)
        assertTrue(computer.requests.size <= 3, "${computer.requests.size}")
        assertEquals(setOf("p1", "p2"), server.live().map { it.key.id }.toSet())
    }

    @Test
    fun joiningAProjectIsNotAReasonToStartAgain() = runTest { joinProjects("p1", "p2") }

    @Test
    fun joiningAProjectAsItArrivesIsNotAReasonToStartAgain() = runTest { joinProjects("p2", "p1") }

    private suspend fun TestScope.joinProjects(first: String, second: String) {
        val server = MemorySyncServer()
        val phone = Device(this, server)
        val computer = Device(this, server)
        runCurrent()
        listOf(phone to first, computer to second).forEach { (device, id) ->
            device.notebook.applySync { it.copy(projects = listOf(IdeaProject(id, "App"))) }
        }
        phone.syncNow()
        computer.syncNow()
        assertEquals(listOf(0L), phone.requests.map(Request::after))
        assertEquals(1, computer.requests.count { it.after == 0L })
        settle(phone, computer)
        assertEquals(1, server.live().size)
        assertEquals(1, phone.requests.count { it.after == 0L })
        assertEquals(1, computer.requests.count { it.after == 0L })
    }

    @Test
    fun editWhileWaitingForTheServer() = runTest {
        val phone = device()
        val id = phone.write("A").id
        val answer = CompletableDeferred<Unit>()
        phone.connection.after = { answer.await() }
        phone.syncNow()
        phone.rename(id, "AB")
        phone.write("Otra")
        answer.complete(Unit)
        runCurrent()
        assertEquals(listOf("AB", "Otra"), phone.titles())
        assertEquals(2, server.live().size)
        assertTrue(pendingChanges(phone.contents(), phone.known()).isEmpty())
    }

    @Test
    fun crashBeforeSavingTheState() = runTest {
        val (phone, computer) = devices("Choque", "Borrada")
        val (conflict, deleted) = phone.ideas().map(Idea::id)
        phone.rename(conflict, "Móvil")
        phone.notebook.delete(deleted)
        phone.write("Nueva")
        phone.syncNow()
        computer.rename(conflict, "PC")
        computer.store.saving = { if (it.sent.isEmpty()) error("closed") }
        computer.syncNow()
        val merged = computer.contents()
        assertEquals(setOf("Móvil", "PC (copia)", "Nueva"), merged.ideas.map(Idea::title).toSet())

        computer.store.saving = {}
        computer.syncNow()
        assertEquals(merged, computer.contents())
        settle(computer, phone)
        assertEquals(3, phone.ideas().size)
    }

    @Test
    fun anItemTheServerLostGoesUpAgain() = runTest {
        val phone = device()
        val (edited, deleted) = listOf("Uno", "Dos").map { phone.write(it).id }
        phone.syncNow()
        listOf(edited, deleted).forEach { server.forget(SyncKey(SyncKind.Idea, it)) }
        phone.rename(edited, "Uno otra vez")
        phone.notebook.delete(deleted)
        phone.syncNow()
        assertEquals(listOf("Uno otra vez"), phone.titles())
        assertEquals(listOf(edited), server.live().map { it.key.id })
        assertTrue(pendingChanges(phone.contents(), phone.known()).isEmpty())
    }

    // Sizes

    @Test
    fun hundredAndFiftyIdeas() = runTest {
        val phone = device()
        phone.notebook.applySync { NotebookContents((1..150).map { idea("$it") }) }
        phone.syncNow()
        assertEquals(listOf(100, 50), phone.requests.map { it.changes.size })
        assertEquals(150, server.live().size)
    }

    @Test
    fun tooLongIdea() = runTest {
        val phone = device()
        val long = phone.write("Larga", "ñ".repeat(120_000)).id
        phone.write("Corta")
        phone.syncNow()
        assertEquals(SyncStatus.TooLong("Larga"), phone.status)
        assertEquals(1, phone.requests.size)
        assertEquals(1, server.live().size)

        phone.edit(long) { it.copy(details = "x".repeat(239_000)) }
        phone.syncNow()
        assertEquals(SyncStatus.Ready(currentTime), phone.status)
        assertEquals(2, server.live().size)
    }

    @Test
    fun largeBatch() = runTest {
        val phone = device()
        phone.notebook.applySync { NotebookContents((1..10).map { idea("$it", "ñ".repeat(100_000)) }) }
        phone.syncNow()
        assertEquals(10, server.live().size)
        assertEquals(2, phone.requests.size)
    }

    @Test
    fun aRequestNeverPassesOneMebibyteWithEverythingItCarries() = runTest {
        val phone = device()
        // The data of the hundred ideas fits by little.
        val empty = pendingChanges(NotebookContents(listOf(idea("100"))), emptyMap()).single().data.toString().length
        phone.notebook.applySync { NotebookContents((100..199).map { idea("$it", "x".repeat(10_485 - empty)) }) }
        phone.syncNow()
        assertEquals(100, server.live().size)
        val sizes = phone.requests.map { request ->
            val changes = request.changes.joinToString(",") {
                """{"kind":"idea","id":"${it.key.id}","base":${it.version},"format":1,"deleted":${it.data == null},"data":${it.data}}"""
            }
            """{"p_changes":[$changes],"p_after":${request.after}}""".length
        }
        assertTrue(sizes.all { it <= 1_048_576 }, "$sizes")
    }

    @Test
    fun stopsAfterTwentyRoundsWithoutProgress() = runTest {
        val phone = device()
        phone.write("Idea")
        // An answer that never mentions the idea leaves it pending for ever.
        phone.connection.transform = { SyncBatch(emptyList(), 0) }
        phone.syncNow()
        assertEquals(20, phone.requests.size)
        assertEquals(SyncStatus.Offline, phone.status)
        advanceTimeBy(MINUTE - 1)
        assertEquals(20, phone.requests.size)
    }

    @Test
    fun goesOnSoonWhenTwentyRoundsWereNotEnough() = runTest {
        val phone = device()
        phone.notebook.applySync { NotebookContents((1..2_050).map { idea("$it") }) }
        phone.syncNow()
        assertEquals(20, phone.requests.size)
        assertEquals(SyncStatus.Working, phone.status)
        advanceTimeBy(5_000)
        assertEquals(21, phone.requests.size)
        assertEquals(2_050, server.live().size)
        assertTrue(phone.status is SyncStatus.Ready)
    }

    // The account

    @Test
    fun backsUpOnlyBeforeTheFirstMerge() = runTest {
        val computer = device()
        computer.write("PC")
        computer.syncNow()
        val phone = device()
        phone.write("Móvil")
        val before = phone.contents()
        phone.syncOffline()
        phone.write("Otra")
        phone.syncNow()
        phone.syncNow()
        assertEquals(3, phone.ideas().size)
        assertEquals(listOf(before), phone.store.backups)
    }

    @Test
    fun signOutKeepsIdeasAndTheSameAccountGoesOn() = runTest {
        val (phone, computer) = devices("Idea")
        val contents = phone.contents()
        phone.sync.signOut()
        assertEquals(SyncStatus.SignedOut, phone.status)
        val asked = phone.requests.size
        phone.sync.setVisible(true)
        phone.write("Sin cuenta")
        advanceTimeBy(5 * MINUTE)
        assertEquals(asked, phone.requests.size)
        assertEquals(contents.ideas, phone.ideas().dropLast(1))

        phone.sync.signIn()
        runCurrent()
        assertFalse(phone.sync.confirmAccount.value)
        settle(phone, computer)
        assertEquals(listOf("Idea", "Sin cuenta"), computer.titles())
        assertEquals(1, phone.store.backups.size)
    }

    @Test
    fun aSignInFinishedAfterARestartRemembersItsFailure() = runTest {
        val phone = device()
        phone.sync.signOut()
        assertFalse(phone.sync.signInFailed.value)
        phone.account.finishing = { error("no network") }

        assertFailsWith<IllegalStateException> { phone.sync.finishSignIn("code") }
        assertTrue(phone.sync.signInFailed.value)
        phone.sync.forgetSignInFailure()
        assertFalse(phone.sync.signInFailed.value)

        assertFailsWith<IllegalStateException> { phone.sync.finishSignIn("code") }
        phone.sync.signIn()
        assertFalse(phone.sync.signInFailed.value)
    }

    @Test
    fun aFailureItsCallerSeesOrACancellationIsNotRemembered() = runTest {
        val phone = device()
        phone.account.signingIn = { error("no network") }
        assertFailsWith<IllegalStateException> { phone.sync.signIn() }
        assertFalse(phone.sync.signInFailed.value)

        phone.account.signingIn = { awaitCancellation() }
        val screen = launch { phone.sync.signIn() }
        runCurrent()
        screen.cancelAndJoin()
        assertFalse(phone.sync.signInFailed.value)
    }

    /** Finishes a sign-in after a restart, which fails with [meanwhile] in between. */
    private suspend fun TestScope.failUnseen(phone: Device, meanwhile: suspend () -> Unit) {
        val answer = CompletableDeferred<Unit>()
        phone.account.finishing = { answer.await(); error("no longer valid") }
        launch { runCatching { phone.sync.finishSignIn("code") } }
        runCurrent()
        meanwhile()
        answer.complete(Unit)
        runCurrent()
    }

    @Test
    fun aSignInReplacedByAnotherDoesNotReportItsFailure() = runTest {
        val phone = device(user = null)
        failUnseen(phone) {
            phone.account.signingIn = { awaitCancellation() }
            backgroundScope.launch { phone.sync.signIn() }
            runCurrent()
        }
        assertFalse(phone.sync.signInFailed.value)
    }

    @Test
    fun aSignInEndedBySigningOutDoesNotReportItsFailure() = runTest {
        val phone = device()
        failUnseen(phone) { phone.sync.signOut() }
        assertFalse(phone.sync.signInFailed.value)

        // The next one counts again.
        failUnseen(phone) {}
        assertTrue(phone.sync.signInFailed.value)
        phone.sync.signOut()
        assertFalse(phone.sync.signInFailed.value)
    }

    @Test
    fun anIdeaDeletedWithTheSessionClosedIsDeletedElsewhereAfterSigningInAgain() = runTest {
        val (phone, computer) = devices("Uno", "Dos")
        assertFalse(device(user = null).sync.hasSynchronized())
        computer.sync.signOut()
        assertTrue(computer.sync.hasSynchronized())
        computer.notebook.delete(computer.ideas().first { it.title == "Uno" }.id)
        computer.sync.signIn()
        settle(computer, phone)
        assertEquals(listOf("Dos"), phone.titles())
    }

    @Test
    fun otherAccountWaitsForConfirmation() = runTest {
        val phone = device()
        phone.write("Idea")
        phone.syncNow()
        phone.sync.signOut()
        phone.account.next = "eva"
        phone.sync.signIn()
        phone.sync.setVisible(true)
        phone.write("Otra")
        advanceTimeBy(5 * MINUTE)
        phone.syncNow()
        assertTrue(phone.sync.confirmAccount.value)
        assertTrue(phone.requests.none { it.account == "eva" })
        assertEquals("ana", phone.store.state?.account)

        phone.sync.acceptAccount()
        runCurrent()
        assertFalse(phone.sync.confirmAccount.value)
        val first = phone.requests.first { it.account == "eva" }
        assertEquals(0, first.after)
        assertEquals(listOf(0L, 0L), first.changes.map(SyncItem::version))
        assertEquals(2, server.live("eva").size)
        assertEquals(1, server.live("ana").size)
        assertEquals("eva", phone.store.state?.account)
        assertEquals(2, phone.store.backups.size)
    }

    @Test
    fun decliningTheOtherAccountKeepsTheStateOfTheFirst() = runTest {
        val phone = device()
        phone.write("Idea")
        phone.syncNow()
        val state = phone.store.state
        phone.account.next = "eva"
        phone.sync.signIn()
        runCurrent()
        assertTrue(phone.sync.confirmAccount.value)
        phone.sync.signOut()
        assertFalse(phone.sync.confirmAccount.value)
        phone.account.next = "ana"
        phone.sync.signIn()
        runCurrent()
        assertFalse(phone.sync.confirmAccount.value)
        assertEquals(state, phone.store.state)
        assertTrue(phone.requests.last().changes.isEmpty())
    }

    @Test
    fun signingOutDiscardsTheRunningRequest() = runTest {
        val (phone, computer) = devices("Idea")
        computer.write("PC")
        computer.syncNow()
        // Not even a server that cannot be interrupted delivers its answer.
        val answer = CompletableDeferred<Unit>()
        phone.connection.after = { withContext(NonCancellable) { answer.await() } }
        phone.syncNow()
        val finished = CompletableDeferred<Unit>()
        phone.account.signingOut = { finished.await() }
        val signingOut = launch { phone.sync.signOut() }
        runCurrent()
        // Nothing else starts while the account is still closing.
        assertEquals(SyncStatus.SignedOut, phone.status)
        val asked = phone.requests.size
        phone.sync.setVisible(true)
        answer.complete(Unit)
        advanceTimeBy(2 * MINUTE)
        assertEquals(asked, phone.requests.size)
        finished.complete(Unit)
        signingOut.join()
        assertEquals(listOf("Idea"), phone.titles())
        assertEquals(SyncStatus.SignedOut, phone.status)
    }

    @Test
    fun signingOutAsTheAppOpensStartsNothing() = runTest {
        val phone = Device(this, server)
        phone.sync.setVisible(true)
        phone.account.signingOut = { awaitCancellation() }
        // Before the engine has heard of the account.
        backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { phone.sync.signOut() }
        advanceTimeBy(2 * MINUTE)
        assertEquals(SyncStatus.SignedOut, phone.status)
        assertTrue(phone.requests.isEmpty())
    }

    @Test
    fun signingOutAndInAgainDiscardsTheRunningRequest() = runTest {
        val phone = device()
        phone.write("Idea")
        val answer = CompletableDeferred<Unit>()
        phone.connection.after = { withContext(NonCancellable) { answer.await() } }
        phone.connection.transform = { batch ->
            val strange = pendingChanges(NotebookContents(listOf(idea("strange"))), emptyMap()).single()
            batch.copy(items = batch.items + strange)
        }
        phone.syncNow()
        phone.sync.signOut()
        phone.sync.signIn()
        runCurrent()
        assertEquals(1, phone.connection.mostRunning)
        // Only the answer that was already on its way is strange.
        val strange = phone.connection.transform
        phone.connection.transform = { batch -> phone.connection.transform = { it }; strange(batch) }
        answer.complete(Unit)
        runCurrent()
        assertEquals(listOf("Idea"), phone.titles())
        assertEquals(1, server.live().size)
        assertEquals(1, phone.connection.mostRunning)
        assertEquals(SyncStatus.Ready(currentTime), phone.status)
    }

    @Test
    fun signingInWhileAnAnswerIsBeingSavedSynchronizesAtOnce() = runTest {
        val (phone, computer) = devices("Idea")
        computer.write("PC")
        computer.syncNow()
        val written = CompletableDeferred<Unit>()
        phone.repository.writing = { withContext(NonCancellable) { written.await() } }
        phone.syncNow()
        phone.account.next = "eva"
        launch { phone.sync.signIn() }
        runCurrent()
        written.complete(Unit)
        runCurrent()
        // Asking for the confirmation is what the first attempt with another account does.
        assertTrue(phone.sync.confirmAccount.value)
    }

    @Test
    fun anAccountChangedDuringTheRequestDiscardsItsResult() = runTest {
        val computer = device()
        computer.write("De Ana")
        computer.syncNow()
        val phone = device()
        phone.account.next = "eva"
        // The answer arrives before the engine hears of the new account.
        phone.connection.after = { phone.account.signIn() }
        phone.syncNow()
        assertTrue(phone.ideas().isEmpty())
        assertTrue(phone.store.state!!.known.isEmpty())
        assertEquals(SyncStatus.Ready(null), phone.status)
    }

    @Test
    fun anAccountChangedJustBeforeTheRequestReceivesNothing() = runTest {
        val phone = device()
        phone.write("Secreto de Ana")
        // The engine shows this status after checking the account and before calling the server.
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            phone.sync.status.first { it == SyncStatus.Working }
            phone.account.user.value = SyncUser("bob", "bob@example.com")
        }

        phone.syncNow()

        assertEquals("bob", phone.account.user.value?.id)
        assertTrue(server.items("bob").isEmpty())
        assertTrue(phone.requests.isEmpty())
    }

    @Test
    fun expired() = runTest {
        val phone = device()
        phone.sync.setVisible(true)
        phone.connection.before = { throw SessionExpired() }
        phone.syncNow()
        assertEquals(SyncStatus.Expired, phone.status)
        phone.connection.before = {}
        phone.write("Idea")
        advanceTimeBy(60 * MINUTE)
        phone.syncNow()
        assertEquals(1, phone.requests.size)

        phone.sync.signIn()
        runCurrent()
        assertEquals(SyncStatus.Ready(currentTime), phone.status)
        assertEquals(1, server.live().size)
    }

    @Test
    fun signingInWithoutFinishingLeavesTheSessionExpired() = runTest {
        val phone = device()
        phone.connection.before = { throw SessionExpired() }
        phone.syncNow()
        phone.account.signingIn = { error("closed the browser") }
        assertFailsWith<IllegalStateException> { phone.sync.signIn() }
        runCurrent()
        assertEquals(SyncStatus.Expired, phone.status)
    }

    @Test
    fun finishingASignInOfTheSameAccountEndsTheExpiry() = runTest {
        val phone = device()
        phone.connection.before = { throw SessionExpired() }
        phone.write("Uno")
        phone.syncNow()
        assertEquals(SyncStatus.Expired, phone.status)
        phone.connection.before = {}

        phone.account.pending = "ana"
        phone.sync.finishSignIn("code")
        runCurrent()

        assertEquals(SyncStatus.Ready(currentTime), phone.status)
        assertEquals(1, server.live().size)
    }

    @Test
    fun aCodeNobodyAskedForDoesNotDisturbTheSession() = runTest {
        val phone = device()
        phone.syncNow()
        val before = phone.requests.size
        val status = phone.status
        advanceTimeBy(1_000)

        phone.sync.finishSignIn("code")
        runCurrent()

        assertEquals(before, phone.requests.size)
        assertEquals(status, phone.status)
    }

    @Test
    fun updateRequired() = runTest {
        val (phone, computer) = devices("Idea")
        val id = phone.ideas().single().id
        computer.rename(id, "Nueva")
        computer.syncNow()
        val contents = phone.contents()
        val state = phone.store.state
        phone.connection.before = { throw UpdateRequired() }
        phone.sync.setVisible(true)
        runCurrent()
        assertEquals(SyncStatus.UpdateRequired, phone.status)

        // Data of a newer version of the app.
        phone.connection.before = {}
        phone.connection.transform = { batch ->
            batch.copy(items = batch.items.map { it.copy(data = JsonObject(it.data!! + ("future" to JsonPrimitive(true)))) })
        }
        phone.syncNow()
        assertEquals(SyncStatus.UpdateRequired, phone.status)
        assertEquals(contents, phone.contents())
        assertEquals(state, phone.store.state)
        val asked = phone.requests.size
        advanceTimeBy(60 * MINUTE)
        assertEquals(asked, phone.requests.size)
    }

    // The notebook

    @Test
    fun synchronizesBeforeTheScreenLoadsTheNotebook() = runTest {
        val phone = device()
        phone.repository.replace(NotebookContents(listOf(idea("1"))))
        assertNull(phone.notebook.contents.value)
        phone.syncNow()
        assertEquals(1, server.live().size)
    }

    @Test
    fun anUnreadableNotebookIsNotAnEmptyOne() = runTest {
        val (phone, _) = devices("Idea")
        val asked = phone.requests.size
        val state = phone.store.state
        phone.repository.unreadable = true
        phone.syncNow()
        assertEquals(asked, phone.requests.size)
        assertEquals(state, phone.store.state)
        assertEquals(SyncStatus.Offline, phone.status)

        // It may also stop being readable while the server answers.
        phone.repository.unreadable = false
        phone.connection.after = { phone.repository.unreadable = true }
        phone.syncNow()
        assertEquals(SyncStatus.Offline, phone.status)
        assertEquals(state, phone.store.state)
        phone.repository.unreadable = false
        assertEquals(1, phone.ideas().size)
        assertEquals(1, server.live().size)
    }

    // When

    @Test
    fun changesAreGatheredAlsoOutOfSight() = runTest {
        val phone = device()
        phone.syncNow()
        phone.requests.clear()
        repeat(3) {
            phone.write("Idea $it")
            advanceTimeBy(500)
        }
        val last = currentTime - 500
        advanceTimeBy(MINUTE * 5)
        val request = phone.requests.single()
        assertEquals(last + 3_000, request.at)
        assertEquals(3, request.changes.size)
    }

    @Test
    fun savingSettingsAsksNothing() = runTest {
        val phone = device()
        phone.syncNow()
        phone.notebook.setDefaultReminder(ReminderPreset.entries.last())
        advanceTimeBy(MINUTE)
        assertEquals(1, phone.requests.size)
    }

    @Test
    fun syncsEveryMinuteOnlyWhileVisible() = runTest {
        val phone = device()
        phone.sync.setVisible(true)
        advanceTimeBy(2 * MINUTE + 1)
        assertEquals(listOf(0L, MINUTE, 2 * MINUTE), phone.requests.map(Request::at))
        phone.sync.setVisible(false)
        advanceTimeBy(10 * MINUTE)
        assertEquals(3, phone.requests.size)
        phone.sync.setVisible(true)
        runCurrent()
        assertEquals(4, phone.requests.size)
    }

    @Test
    fun visibleBeforeTheAccountIsKnown() = runTest {
        val phone = device(user = null)
        phone.sync.setVisible(true)
        runCurrent()
        assertTrue(phone.requests.isEmpty())
        phone.account.signIn()
        runCurrent()
        assertEquals(1, phone.requests.size)
    }

    @Test
    fun backoff() = runTest {
        val phone = device()
        phone.sync.setVisible(true)
        phone.connection.before = { error("offline") }
        advanceTimeBy(46 * MINUTE)
        phone.write("Un cambio tampoco se adelanta")
        advanceTimeBy(10 * MINUTE)
        assertEquals(listOf(0L, 1, 3, 7, 15, 30, 45), phone.requests.map { it.at / MINUTE })

        phone.syncNow()
        phone.sync.setVisible(true)
        runCurrent()
        assertEquals(9, phone.requests.size)
        phone.connection.before = {}
        phone.syncNow()
        phone.connection.before = { error("offline") }
        phone.requests.clear()
        phone.syncNow()
        advanceTimeBy(MINUTE + 1)
        assertEquals(2, phone.requests.size)
    }

    @Test
    fun aTimeoutOfTheServerIsAFailureLikeAnyOther() = runTest {
        val phone = device()
        phone.connection.before = { withTimeout(1_000) { awaitCancellation() } }
        phone.syncNow()
        advanceTimeBy(1_001)
        assertEquals(SyncStatus.Offline, phone.status)
        phone.connection.before = {}
        advanceTimeBy(MINUTE)
        assertEquals(2, phone.requests.size)
        assertTrue(phone.status is SyncStatus.Ready)
    }

    @Test
    fun neverTwoAtOnceAndOnlyOneMoreWaits() = runTest {
        val phone = device()
        phone.connection.before = { delay(10_000) }
        phone.syncNow()
        assertEquals(SyncStatus.Working, phone.status)
        repeat(5) {
            phone.sync.setVisible(true)
            phone.syncNow()
        }
        advanceTimeBy(30_000)
        assertEquals(2, phone.requests.size)
        assertEquals(1, phone.connection.mostRunning)
    }

    @Test
    fun applyingRemoteChangesDoesNotAskAgain() = runTest {
        val (phone, computer) = devices("Idea")
        computer.write("PC")
        computer.syncNow()
        val asked = phone.requests.size
        phone.syncNow()
        advanceTimeBy(10 * MINUTE)
        assertEquals(asked + 1, phone.requests.size)
        assertEquals(2, phone.ideas().size)
    }

    private fun idea(id: String, details: String = "") =
        Idea(id, "Idea $id", details, favorite = false, createdAt = 10, updatedAt = 10)
}
