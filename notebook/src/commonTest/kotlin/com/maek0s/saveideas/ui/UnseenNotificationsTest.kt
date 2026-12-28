package com.maek0s.saveideas.ui

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaSubmission
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UnseenNotificationsTest {
    private val plain = Idea("a", "Luz", "", favorite = false, createdAt = 0, updatedAt = 0)
    private val reminded = plain.copy(id = "b", remindAt = 1)
    private val sent = plain.copy(id = "c", submission = IdeaSubmission("https://claude.ai/code/x", 1))

    @Test
    fun saysOnlyWhatIsMissed() {
        val off = "Las notificaciones están desactivadas y no te llegarán"
        assertEquals("$off los recordatorios.", unseenNotifications(listOf(plain, reminded), following = true))
        assertEquals("$off las novedades de las ideas enviadas.", unseenNotifications(listOf(sent), following = true))
        assertEquals(
            "$off los recordatorios ni las novedades de las ideas enviadas.",
            unseenNotifications(listOf(sent, reminded), following = true),
        )
    }

    @Test
    fun saysThatRemindersMayBeLateOnlyWhenThereAreSome() {
        assertEquals("Android puede retrasar los recordatorios.", lateReminders(listOf(plain, reminded)))
        assertNull(lateReminders(listOf(plain, sent)))
    }

    @Test
    fun saysNothingWhenNothingWouldArrive() {
        assertNull(unseenNotifications(emptyList(), following = true))
        assertNull(unseenNotifications(listOf(plain), following = true))
        assertNull(unseenNotifications(listOf(sent), following = false))
    }
}
