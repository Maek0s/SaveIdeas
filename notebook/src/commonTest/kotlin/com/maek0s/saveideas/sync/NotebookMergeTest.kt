package com.maek0s.saveideas.sync

import com.maek0s.saveideas.application.sync.SyncItem
import com.maek0s.saveideas.application.sync.SyncKey
import com.maek0s.saveideas.application.sync.SyncKind
import com.maek0s.saveideas.application.sync.copyTitle
import com.maek0s.saveideas.application.sync.merge
import com.maek0s.saveideas.application.sync.pendingChanges
import com.maek0s.saveideas.application.sync.syncData
import com.maek0s.saveideas.domain.ClaudeAnswer
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCategory
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaProgress
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.ManualCheck
import com.maek0s.saveideas.domain.NotebookContents
import com.maek0s.saveideas.domain.ProjectColor
import com.maek0s.saveideas.domain.ProjectIcon
import com.maek0s.saveideas.domain.NotebookSettings
import com.maek0s.saveideas.domain.ReminderPreset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val NOW = 1_000L

class NotebookMergeTest {
    private val original = idea("1", "Idea", "Detalles")

    // Different data changed on each side

    @Test
    fun favoriteHereAndTitleThere() {
        val merged = mergeIdeas(original, original.copy(favorite = true), original.copy(title = "Nueva", updatedAt = 20))
        assertEquals(listOf(original.copy(title = "Nueva", favorite = true, updatedAt = 20)), merged.ideas)
    }

    @Test
    fun titleHereAndDetailsThere() {
        val merged = mergeIdeas(
            original, original.copy(title = "Nueva", updatedAt = 30), original.copy(details = "Otros", updatedAt = 20),
        )
        assertEquals(listOf(original.copy(title = "Nueva", details = "Otros", updatedAt = 30)), merged.ideas)
    }

    @Test
    fun differentProject() {
        val projects = listOf(IdeaProject("p1", "Uno"), IdeaProject("p2", "Dos"))
        val base = NotebookContents(listOf(original), projects = projects)
        val merged = Sync(base).merge(
            base.copy(ideas = listOf(original.copy(projectId = "p1"))),
            base.copy(ideas = listOf(original.copy(projectId = "p2"))),
        )
        assertEquals("p2", merged.ideas.single().projectId)
    }

    @Test
    fun completedThereReminderHere() {
        val completion = IdeaCompletion(50)
        val merged = mergeIdeas(original, original.copy(remindAt = 90, updatedAt = 40), original.copy(completion = completion))
        assertEquals(completion, merged.ideas.single().completion)
        assertNull(merged.ideas.single().remindAt)
    }

    @Test
    fun unfinishedOnOneSideAndRenamedOnTheOther() {
        val unfinished = original.copy(unfinished = true)
        val renamed = original.copy(title = "Nueva")
        val both = listOf(original.copy(title = "Nueva", unfinished = true))
        assertEquals(both, mergeIdeas(original, unfinished, renamed).ideas)
        assertEquals(both, mergeIdeas(original, renamed, unfinished).ideas)
        assertEquals(listOf(renamed), mergeIdeas(unfinished, original, unfinished.copy(title = "Nueva")).ideas)
    }

    @Test
    fun completedOnOneSideAndUnfinishedOnTheOther() {
        val completed = original.copy(completion = IdeaCompletion(50))
        val unfinished = original.copy(unfinished = true)
        assertEquals(listOf(completed), mergeIdeas(original, unfinished, completed).ideas)
        assertEquals(listOf(completed), mergeIdeas(original, completed, unfinished).ideas)
    }

    @Test
    fun theCopyOfAnUnfinishedIdeaIsUnfinished() {
        val merged = mergeIdeas(
            original, original.copy(title = "Aquí", unfinished = true), original.copy(title = "Allí"),
        )
        assertEquals(listOf(true, true), merged.ideas.map { it.unfinished })
    }

    @Test
    fun reopenedThereAndRenamedHere() {
        val completed = original.copy(completion = IdeaCompletion(50))
        val merged = mergeIdeas(
            completed, completed.copy(title = "Nueva"), completed.copy(completion = null, reopenedAt = 60),
        )
        assertEquals(listOf(original.copy(title = "Nueva", reopenedAt = 60)), merged.ideas)
    }

    @Test
    fun twoSends() {
        val earlier = original.copy(submission = IdeaSubmission("https://example.com/1", 50))
        val later = original.copy(submission = IdeaSubmission("https://example.com/2", 60))
        assertEquals(later.submission, mergeIdeas(original, later, earlier).ideas.single().submission)
        assertEquals(later.submission, mergeIdeas(original, earlier, later).ideas.single().submission)
    }

    @Test
    fun aDoubtfulSendDoesNotHideAConfirmedOne() {
        val sent = original.copy(submission = IdeaSubmission("https://example.com/1", 50))
        val doubtful = original.copy(unconfirmedSendAt = 60)
        assertEquals(listOf(sent), mergeIdeas(original, sent, doubtful).ideas)
        assertEquals(listOf(sent), mergeIdeas(original, doubtful, sent).ideas)
    }

    // The same text changed on both sides

    @Test
    fun sameTextOnBothSides() {
        val edited = original.copy(title = "Nueva", details = "Otros")
        assertEquals(
            listOf(edited.copy(updatedAt = 30)),
            mergeIdeas(original, edited.copy(updatedAt = 20), edited.copy(updatedAt = 30)).ideas,
        )
    }

    @Test
    fun differentDetails() {
        val base = NotebookContents(listOf(original), listOf(IdeaCategory("c", "Cine")), listOf(IdeaProject("p", "App")))
        val local = original.copy(
            details = "Aquí", favorite = true, updatedAt = 30, categoryIds = listOf("c"), projectId = "p", remindAt = 90,
            submission = IdeaSubmission("https://example.com/1", 50), unconfirmedSendAt = 60, reopenedAt = 40,
            legacyTags = listOf("Cine"),
        )
        val merged = Sync(base).merge(
            base.copy(ideas = listOf(local)),
            base.copy(ideas = listOf(original.copy(details = "Allí", updatedAt = 20))),
        )
        assertEquals(
            listOf(
                local.copy(details = "Allí"),
                Idea(
                    "new-1", "Idea (copia)", "Aquí", favorite = false, createdAt = NOW, updatedAt = NOW,
                    categoryIds = listOf("c"), projectId = "p", legacyTags = listOf("Cine"),
                ),
            ),
            merged.ideas,
        )
    }

    @Test
    fun theCopyKeepsATitleChangedOnlyHere() {
        val merged = mergeIdeas(original, original.copy(title = "Mía", details = "Aquí"), original.copy(details = "Allí"))
        assertEquals(listOf("Idea" to "Allí", "Mía (copia)" to "Aquí"), merged.ideas.map { it.title to it.details })
    }

    @Test
    fun differentTextWithoutACommonVersionMakesACopy() {
        val merged = mergeIdeas(null, original.copy(details = "Aquí"), original.copy(details = "Allí"))
        assertEquals(listOf("Allí", "Aquí"), merged.ideas.map(Idea::details))
    }

    @Test
    fun sameTextWithoutACommonVersionKeepsTheDataOfBoth() {
        val sent = original.copy(submission = IdeaSubmission("https://example.com/1", 50))
        assertEquals(
            listOf(sent.copy(favorite = true)),
            mergeIdeas(null, sent, original.copy(favorite = true)).ideas,
        )
    }

    @Test
    fun longTitleCopy() {
        assertEquals("a".repeat(132) + " (copia)", copyTitle("a".repeat(132)))
        assertEquals("a".repeat(133), copyTitle("a".repeat(133)))
        assertEquals("a".repeat(140), copyTitle("a".repeat(140)))
    }

    // Deleted ideas

    @Test
    fun deletedThereUnchangedHere() {
        assertTrue(mergeIdeas(original, original, null).ideas.isEmpty())
    }

    @Test
    fun deletedThereEditedHere() {
        val sync = Sync(contents(original))
        val edited = contents(original.copy(details = "Aquí"))
        val merged = sync.merge(edited, contents())
        assertEquals(edited, merged)
        val pending = pendingChanges(merged, sync.newBase).single()
        assertEquals(sync.newBase.getValue(pending.key).version, pending.version)
        assertEquals(edited.syncData()[pending.key], pending.data)
    }

    @Test
    fun deletedHereEditedThere() {
        val edited = original.copy(details = "Allí")
        assertEquals(listOf(edited), mergeIdeas(original, null, edited).ideas)
    }

    @Test
    fun deletedHereUnchangedThere() {
        val sync = Sync(contents(original))
        val merged = sync.merge(contents(), contents(original), resent = true)
        assertTrue(merged.ideas.isEmpty())
        val key = SyncKey(SyncKind.Idea, "1")
        assertEquals(listOf(SyncItem(key, sync.newBase.getValue(key).version, null)), pendingChanges(merged, sync.newBase))
    }

    @Test
    fun deletedOnBothSides() {
        val sync = Sync(contents(original))
        val merged = sync.merge(contents(), contents())
        assertTrue(merged.ideas.isEmpty())
        assertTrue(pendingChanges(merged, sync.newBase).isEmpty())
    }

    @Test
    fun aFiredReminderDoesNotBringBackADeletedIdea() {
        val reminding = original.copy(remindAt = 90)
        assertTrue(mergeIdeas(reminding, original, null).ideas.isEmpty())
        assertTrue(mergeIdeas(reminding, null, original).ideas.isEmpty())
    }

    @Test
    fun aDeletedCategoryDoesNotBringBackADeletedIdea() {
        val base = NotebookContents(listOf(original.copy(categoryIds = listOf("c"))), listOf(IdeaCategory("c", "Cine")))
        val sync = Sync(base)
        assertEquals(NotebookContents(), sync.merge(contents(original), contents()))
        assertEquals(NotebookContents(), Sync(base).merge(contents(), contents(original)))
    }

    // Projects and categories

    @Test
    fun deletedProjectRenamedHere() {
        val base = NotebookContents(listOf(original.copy(projectId = "p")), projects = listOf(IdeaProject("p", "App")))
        val renamed = base.copy(projects = listOf(IdeaProject("p", "Web")))
        assertEquals(contents(original), Sync(base).merge(renamed, contents(original)))
        val sync = Sync(base)
        val merged = sync.merge(contents(original), renamed)
        assertEquals(contents(original), merged)
        assertTrue(pendingChanges(merged, sync.newBase).any { it.key == SyncKey(SyncKind.Project, "p") && it.data == null })
    }

    @Test
    fun deletedCategory() {
        val cinema = IdeaCategory("c1", "Cine")
        val base = NotebookContents(
            listOf(original.copy(favorite = true, categoryIds = listOf("c1", "c2"))), listOf(cinema, IdeaCategory("c2", "Guion")),
        )
        // The idea itself has not arrived changed.
        val merged = Sync(base).merge(base, base.copy(categories = listOf(cinema)))
        assertEquals(
            NotebookContents(listOf(original.copy(favorite = true, categoryIds = listOf("c1"))), listOf(cinema)), merged,
        )
    }

    @Test
    fun renamedOnBothSidesKeepsTheRemoteName() {
        fun named(name: String) = NotebookContents(projects = listOf(IdeaProject("p", name)))
        assertEquals(named("Allí"), Sync(named("App")).merge(named("Aquí"), named("Allí")))
        assertEquals(named("Aquí"), Sync(named("App")).merge(named("Aquí"), named("App"), resent = true))
    }

    @Test
    fun theNameTheIconAndTheColorOfAProjectAreMergedApart() {
        fun styled(name: String, icon: ProjectIcon?, color: ProjectColor?) =
            NotebookContents(projects = listOf(IdeaProject("p", name, icon, color)))
        val merged = Sync(styled("App", null, null))
            .merge(styled("App", ProjectIcon.Phone, ProjectColor.Teal), styled("Web", null, ProjectColor.Pink))
        assertEquals(styled("Web", ProjectIcon.Phone, ProjectColor.Pink), merged)
    }

    @Test
    fun sameProjectName() {
        val local = NotebookContents(listOf(original.copy(projectId = "a")), projects = listOf(IdeaProject("a", "App")))
        val theirs = idea("2", "Otra", "", projectId = "b")
        val sync = Sync()
        val merged = sync.merge(local, NotebookContents(listOf(theirs), projects = listOf(IdeaProject("b", "app"))))
        assertEquals(local.copy(ideas = local.ideas + theirs.copy(projectId = "a")), merged)
        val pending = pendingChanges(merged, sync.newBase)
        assertNull(pending.single { it.key == SyncKey(SyncKind.Project, "b") }.data)
        assertEquals(SyncKey(SyncKind.Project, "b"), pending.last().key)
    }

    @Test
    fun sameProjectNameBothSides() {
        val here = NotebookContents(listOf(original.copy(projectId = "a")), projects = listOf(IdeaProject("a", "App")))
        val there = NotebookContents(listOf(idea("2", "Otra", "", projectId = "b")), projects = listOf(IdeaProject("b", "app")))
        val merged = listOf(Sync().merge(here, there), Sync().merge(there, here))
        merged.forEach {
            assertEquals(listOf(IdeaProject("a", "App")), it.projects)
            assertEquals(listOf("a", "a"), it.ideas.map(Idea::projectId))
        }
    }

    @Test
    fun sameCategoryNameKeepsOneReferenceToIt() {
        val base = NotebookContents(categories = listOf(IdeaCategory("a", "Producción")))
        val tagged = original.copy(categoryIds = listOf("b", "a"))
        val merged = Sync().merge(base, NotebookContents(listOf(tagged), listOf(IdeaCategory("b", "produccion"))))
        assertEquals(NotebookContents(listOf(original.copy(categoryIds = listOf("a"))), base.categories), merged)
    }

    @Test
    fun anIdeaWrittenBeforeHearingThatItsProjectWasJoinedFollowsIt() {
        val base = NotebookContents(projects = listOf(IdeaProject("b", "App")))
        val local = base.copy(ideas = listOf(original.copy(projectId = "b")))
        val joined = NotebookContents(projects = listOf(IdeaProject("a", "app")))
        assertEquals(joined.copy(ideas = listOf(original.copy(projectId = "a"))), Sync(base).merge(local, joined))
    }

    @Test
    fun aProjectRenamedHereAndJoinedThereFollowsTheOneThatReplacedIt() {
        val base = NotebookContents(projects = listOf(IdeaProject("c", "App")))
        val renamed = NotebookContents(listOf(original.copy(projectId = "c")), projects = listOf(IdeaProject("c", "Web")))
        val joined = NotebookContents(projects = listOf(IdeaProject("a", "App"), IdeaProject("b", "Web")))
        assertEquals("a", Sync(base).merge(renamed, joined).ideas.single().projectId)
    }

    // Reminders; the test merges at NOW

    @Test
    fun aReminderMovedHereStaysWhenTheEarlierOneFiredThere() {
        val base = original.copy(remindAt = NOW)
        val moved = original.copy(remindAt = NOW + 90, updatedAt = 40)
        val sync = Sync(contents(base))
        val merged = sync.merge(contents(moved), contents(original))
        assertEquals(NOW + 90, merged.ideas.single().remindAt)
        assertEquals(merged, merge(merged, sync.base, sync.received, NOW + 1) { error("Copy") })
        assertEquals(merged, merge(merged, sync.newBase, sync.received, NOW + 1) { error("Copy") })
        assertEquals(listOf(ideaKey), pendingChanges(merged, sync.newBase).map(SyncItem::key))
    }

    @Test
    fun aReminderThatFiredThereDoesNotFireHere() {
        val sync = Sync(contents(original.copy(remindAt = 90)))
        val merged = sync.merge(contents(original.copy(remindAt = 90)), contents(original))
        assertNull(merged.ideas.single().remindAt)
        assertTrue(pendingChanges(merged, sync.newBase).isEmpty())
    }

    @Test
    fun aFutureReminderRemovedThereIsAChange() {
        val sync = Sync(contents(original.copy(remindAt = NOW + 1)))
        val moved = original.copy(remindAt = NOW + 90, updatedAt = 40)
        val merged = sync.merge(contents(moved), contents(original.copy(updatedAt = 30)))
        assertNull(merged.ideas.single().remindAt)
        // Also when its time has come before repeating the merge.
        assertEquals(merged, merge(merged, sync.base, sync.received, NOW + 1) { error("Copy") })
    }

    // Repeating and what is left to send

    @Test
    fun firstMergeKeepsEverything() {
        val local = contents(idea("1", "Uno"), idea("2", "Dos"))
        val remote = contents(idea("3", "Uno"), idea("4", "Cuatro"), idea("5", "Cinco"))
        val sync = Sync()
        val merged = sync.merge(local, remote)
        assertEquals(local.ideas + remote.ideas, merged.ideas)
        assertEquals(listOf("1", "2"), pendingChanges(merged, sync.newBase).map { it.key.id })
    }

    @Test
    fun mergingTwiceChangesNothing() {
        val base = NotebookContents(
            listOf(
                original,
                idea("2", "Borrada aquí"),
                idea("3", "Borrada allí"),
                idea("4", "Borrada aquí y editada"),
                idea("5", "Borrada allí y editada", projectId = "p"),
            ),
            projects = listOf(IdeaProject("p", "Viejo")),
        )
        val local = NotebookContents(
            listOf(
                original.copy(details = "Aquí", favorite = true, projectId = "b"),
                base.ideas[2],
                base.ideas[4].copy(details = "Aquí"),
            ),
            listOf(IdeaCategory("d", "Cine")),
            base.projects + IdeaProject("b", "App"),
        )
        val remote = NotebookContents(
            listOf(
                original.copy(details = "Allí", categoryIds = listOf("c")),
                base.ideas[1],
                base.ideas[3].copy(details = "Allí"),
            ),
            listOf(IdeaCategory("c", "cine")),
            listOf(IdeaProject("a", "app")),
        )
        val sync = Sync(base)
        val merged = sync.merge(local, remote)
        assertEquals(4, merged.ideas.size)
        assertEquals(1, merged.ideas.count { it.title.endsWith("(copia)") })
        assertEquals(merged, merge(merged, sync.base, sync.received, NOW) { error("Second copy") })
        assertEquals(merged, merge(merged, sync.newBase, sync.received, NOW) { error("Second copy") })
        assertEquals(merged, merge(merged, sync.newBase, emptyList(), NOW) { error("Second copy") })

        val accepted = accept(sync.newBase, pendingChanges(merged, sync.newBase))
        assertTrue(pendingChanges(merged, accepted).isEmpty())
        assertEquals(merged.syncData(), accepted.filterValues { it.data != null }.mapValues { it.value.data })
    }

    @Test
    fun changesGoInTheOrderTheyDependOnEachOther() {
        val base = accept(emptyMap(), pendingChanges(NotebookContents(projects = listOf(IdeaProject("old", "Viejo"))), emptyMap()))
        val contents = NotebookContents(listOf(original), listOf(IdeaCategory("c", "Cine")), listOf(IdeaProject("p", "App")))
        val pending = pendingChanges(contents, base)
        assertEquals(listOf("p", "c", "1", "old"), pending.map { it.key.id })
        assertEquals(listOf(0L, 0L, 0L, 1L), pending.map(SyncItem::version))
    }

    @Test
    fun onlyWhatIsMissingInTheServerIsPending() {
        val sync = Sync(contents(original))
        val merged = sync.merge(contents(original), contents(original.copy(details = "Allí")))
        assertTrue(pendingChanges(merged, sync.newBase).isEmpty())
    }

    @Test
    fun settingsStayLocal() {
        val settings = NotebookSettings(ReminderPreset.OneWeek)
        assertEquals(settings, Sync().merge(NotebookContents(settings = settings), contents(original)).settings)
    }

    // The development of an idea

    private val submission = IdeaSubmission("https://claude.ai/code/a", 20)
    private fun testing(first: Boolean = false, second: Boolean = false) = original.copy(
        submission = submission,
        progress = IdeaProgress(
            DevelopmentStage.Testing, "https://github.com/a/b/pull/1",
            checks = listOf(ManualCheck("Abrir", first), ManualCheck("Girar", second)),
        ),
    )

    @Test
    fun whatWasTriedInEachDeviceCounts() {
        assertEquals(listOf(testing(first = true)), mergeIdeas(testing(), testing(first = true), testing()).ideas)
        assertEquals(listOf(testing()), mergeIdeas(testing(first = true), testing(), testing(first = true).copy(favorite = true)).ideas.map { it.copy(favorite = false) })
        val both = mergeIdeas(testing(), testing(first = true), testing(second = true)).ideas.single()
        assertEquals(IdeaCompletion(NOW, "https://github.com/a/b/pull/1"), both.completion)
        assertNull(both.progress)
    }

    @Test
    fun theDevelopmentGoesWithTheLatestSend() {
        val again = original.copy(submission = submission.copy(sentAt = 30))
        assertEquals(listOf(again), mergeIdeas(testing(), testing(first = true), again).ideas)
        assertEquals(listOf(again), mergeIdeas(testing(), again, testing(first = true)).ideas)
    }

    @Test
    fun theLatestAnswerOfClaudeStays() {
        val first = testing().copy(answer = ClaudeAnswer("Una", "https://github.com/a/b/pull/1", 30))
        val later = testing().copy(answer = ClaudeAnswer("Otra", "https://github.com/a/b/pull/2", 40))
        assertEquals(listOf(first), mergeIdeas(testing(), first, testing()).ideas)
        assertEquals(listOf(later), mergeIdeas(testing(), later, first).ideas)
        assertEquals(listOf(later), mergeIdeas(testing(), first, later).ideas)
    }

    @Test
    fun learningOfTheDevelopmentDoesNotBringBackADeletedIdea() {
        val sent = original.copy(submission = submission)
        assertTrue(mergeIdeas(sent, testing(), null).ideas.isEmpty())
        assertTrue(mergeIdeas(sent, null, testing()).ideas.isEmpty())
    }

    // Data as the server keeps it

    @Test
    fun nulCharacterIsNotPendingForever() {
        val local = NotebookContents(
            listOf(idea("1", "a\u0000b", "x\uD800y\uDC00z 😀")), projects = listOf(IdeaProject("p", "Ap\u0000p")),
        )
        val sent = pendingChanges(local, emptyMap())
        val stored = sent.single { it.key.kind == SyncKind.Idea }.data!!
        assertEquals(JsonPrimitive("ab"), stored["title"])
        assertEquals(JsonPrimitive("xyz 😀"), stored["details"])
        val base = accept(emptyMap(), sent)
        assertTrue(pendingChanges(local, base).isEmpty())
        val merged = merge(local, emptyMap(), base.values.toList(), NOW) { error("Unexpected copy") }
        assertEquals(local.ideas, merged.ideas)
        assertTrue(pendingChanges(merged, base).isEmpty())
    }

    @Test
    fun explicitNullsAndKeyOrderSurviveTheServer() {
        val contents = contents(original)
        val data = contents.syncData().values.single()
        assertEquals(JsonNull, data["remindAt"])
        val returned = Json.parseToJsonElement(JsonObject(data.entries.reversed().associate { it.key to it.value }).toString())
        val base = mapOf(ideaKey to SyncItem(ideaKey, 1, returned as JsonObject))
        assertTrue(pendingChanges(contents, base).isEmpty())
        assertEquals(contents, merge(NotebookContents(), emptyMap(), base.values.toList(), NOW) { error("Unexpected copy") })
    }

    @Test
    fun dataThatCannotBeUnderstoodFailsTheMerge() {
        val data = contents(original).syncData().values.single()
        val project = NotebookContents(projects = listOf(IdeaProject("1", "App"))).syncData().values.single()
        listOf(
            JsonObject(data + ("future" to JsonPrimitive(true))),
            JsonObject(data - "title"),
            JsonObject(data + ("title" to JsonNull)),
            JsonObject(data + ("id" to JsonPrimitive("2"))),
            project,
        ).forEach { damaged ->
            assertFails { merge(contents(), emptyMap(), listOf(SyncItem(ideaKey, 1, damaged)), NOW) { "new" } }
        }
        val projectKey = SyncKey(SyncKind.Project, "1")
        val damaged = JsonObject(project + ("color" to JsonPrimitive("red")))
        assertFails { merge(contents(), emptyMap(), listOf(SyncItem(projectKey, 1, damaged)), NOW) { "new" } }
    }

    private val ideaKey = SyncKey(SyncKind.Idea, "1")

    private fun mergeIdeas(base: Idea?, local: Idea?, remote: Idea?): NotebookContents =
        Sync(contents(base)).merge(contents(local), contents(remote))

    private fun contents(vararg ideas: Idea?) = NotebookContents(ideas.filterNotNull())

    private fun idea(id: String, title: String, details: String = "", projectId: String? = null) =
        Idea(id, title, details, favorite = false, createdAt = 10, updatedAt = 10, projectId = projectId)
}

/** The server state both devices knew and what one of them receives after the other one synchronized. */
private class Sync(known: NotebookContents = NotebookContents()) {
    val base = accept(emptyMap(), pendingChanges(known, emptyMap()))
    var received = emptyList<SyncItem>()
        private set
    val newBase get() = base + received.associateBy(SyncItem::key)

    /** With [resent], the server also returns what did not change, as it does with items that were just sent. */
    fun merge(local: NotebookContents, remote: NotebookContents, resent: Boolean = false): NotebookContents {
        val server = accept(base, pendingChanges(remote, base))
        received = server.values.filter { resent || it != base[it.key] }
        var copies = 0
        return merge(local, base, received, NOW) { "new-${++copies}" }
    }
}

private fun accept(server: Map<SyncKey, SyncItem>, changes: List<SyncItem>): Map<SyncKey, SyncItem> {
    var version = server.values.maxOfOrNull(SyncItem::version) ?: 0
    return server + changes.associate { it.key to it.copy(version = ++version) }
}
