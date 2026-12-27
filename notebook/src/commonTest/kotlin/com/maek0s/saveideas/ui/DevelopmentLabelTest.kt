package com.maek0s.saveideas.ui

import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaProgress
import com.maek0s.saveideas.domain.IdeaSubmission
import com.maek0s.saveideas.domain.ManualCheck
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DevelopmentLabelTest {
    private val sent = Idea(
        "a", "Luz", "", favorite = false, createdAt = 0, updatedAt = 0,
        submission = IdeaSubmission("https://claude.ai/code/x", 1),
    )
    private fun at(stage: DevelopmentStage, reason: String? = null) = sent.copy(progress = IdeaProgress(stage, reason = reason))
    private val testing = sent.copy(
        progress = IdeaProgress(DevelopmentStage.Testing, checks = listOf(ManualCheck("Abrir", true), ManualCheck("Girar"))),
    )

    @Test
    fun saysWhereTheDevelopmentIs() {
        assertEquals("En desarrollo", developmentLabel(sent))
        assertEquals("Comprobando", developmentLabel(at(DevelopmentStage.Checking)))
        assertEquals("Por probar (1 de 2 hechas)", developmentLabel(testing))
        val single = IdeaProgress(DevelopmentStage.Testing, checks = listOf(ManualCheck("Abrir")))
        assertEquals("Por probar", developmentLabel(sent.copy(progress = single)))
        for (stage in listOf(DevelopmentStage.Stalled, DevelopmentStage.Silent, DevelopmentStage.Blocked)) {
            assertEquals("Necesita tu atención", developmentLabel(at(stage)))
            assertNotNull(developmentNotice(at(stage)))
        }
        assertEquals("Falta una clave", developmentNotice(at(DevelopmentStage.Blocked, "Falta una clave")))
        assertNull(developmentNotice(sent))
    }

    @Test
    fun canBeSentAgainUnlessItsChangesAreOnTheirWay() {
        for (idea in listOf(sent, at(DevelopmentStage.Silent), at(DevelopmentStage.Stalled), at(DevelopmentStage.Blocked))) {
            assertTrue(canSend(idea, null))
            assertFalse(canSend(idea, Delivery.Sending))
        }
        for (idea in listOf(at(DevelopmentStage.Checking), testing, sent.copy(completion = IdeaCompletion(2)))) {
            assertFalse(canSend(idea, null))
        }
    }

    @Test
    fun theSummaryIsEmptyWhenNothingWaits() {
        val silent = at(DevelopmentStage.Silent)
        assertNull(waitingSummary(listOf(sent, at(DevelopmentStage.Checking), testing.copy(completion = IdeaCompletion(2)))))
        assertEquals("1 idea por probar", waitingSummary(listOf(sent, testing)))
        assertEquals("2 necesitan tu atención", waitingSummary(listOf(silent, silent)))
        assertEquals("2 ideas por probar y 1 necesita tu atención", waitingSummary(listOf(testing, silent, testing)))
    }
}
