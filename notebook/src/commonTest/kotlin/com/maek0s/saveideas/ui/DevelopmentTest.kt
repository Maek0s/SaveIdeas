package com.maek0s.saveideas.ui

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaSubmission
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DevelopmentTest {
    private val idea = Idea("a", "Luz", "", favorite = false, createdAt = 0, updatedAt = 0)
    private val sent = idea.copy(submission = IdeaSubmission("https://claude.ai/code/x", 1))

    @Test
    fun onlyANewIdeaThatIsReadyIsOffered() {
        assertTrue(offersDevelopment(new = true, unfinished = false, connected = true))
        assertFalse(offersDevelopment(new = false, unfinished = false, connected = true))
        assertFalse(offersDevelopment(new = true, unfinished = true, connected = true))
        assertFalse(offersDevelopment(new = true, unfinished = false, connected = false))
        assertTrue(offersDevelopment(new = false, unfinished = false, connected = true, wasUnfinished = true))
        assertFalse(offersDevelopment(new = false, unfinished = true, connected = true, wasUnfinished = true))
    }

    @Test
    fun theListOffersWhatCanBeDone() {
        assertTrue(showsDevelopment(idea, connected = true, delivery = null))
        assertFalse(showsDevelopment(idea, connected = false, delivery = null))
        assertFalse(showsDevelopment(idea.copy(unfinished = true), connected = true, delivery = null))
        assertFalse(showsDevelopment(idea.copy(completion = IdeaCompletion(2)), connected = true, delivery = null))
    }

    @Test
    fun aSentIdeaAlwaysLeadsToItsConversation() {
        for (it in listOf(sent, sent.copy(unfinished = true), sent.copy(completion = IdeaCompletion(2)))) {
            assertTrue(showsDevelopment(it, connected = false, delivery = null))
        }
        assertTrue(showsDevelopment(idea.copy(unconfirmedSendAt = 1), connected = false, delivery = null))
    }

    @Test
    fun severalCategoriesFitInOneLabel() {
        assertEquals("Categorías", categoriesLabel(emptyList()))
        assertEquals("Mejoras", categoriesLabel(listOf("Mejoras")))
        assertEquals("Mejoras +2", categoriesLabel(listOf("Mejoras", "Claude", "PC")))
    }
}
