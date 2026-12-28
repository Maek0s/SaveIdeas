package com.maek0s.saveideas.ui

import com.maek0s.saveideas.application.Delivery
import com.maek0s.saveideas.application.SendFailure
import com.maek0s.saveideas.domain.DevelopmentStage
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaCompletion
import com.maek0s.saveideas.domain.IdeaProgress
import com.maek0s.saveideas.domain.IdeaSubmission
import kotlin.test.Test
import kotlin.test.assertEquals

class MascotMoodTest {
    private val draft = Idea("a", "Luz", "", favorite = false, createdAt = 0, updatedAt = 0)
    private val sent = draft.copy(submission = IdeaSubmission("https://claude.ai/code/x", 1))
    private fun at(stage: DevelopmentStage) = sent.copy(progress = IdeaProgress(stage))

    @Test
    fun followsTheDevelopmentOfTheIdea() {
        assertEquals(MascotMood.Resting, mascotMood(draft, null))
        assertEquals(MascotMood.Sending, mascotMood(draft, Delivery.Sending))
        assertEquals(MascotMood.Working, mascotMood(sent, null))
        assertEquals(MascotMood.Checking, mascotMood(at(DevelopmentStage.Checking), null))
        assertEquals(MascotMood.Waiting, mascotMood(at(DevelopmentStage.Testing), null))
        assertEquals(MascotMood.Celebrating, mascotMood(sent.copy(completion = IdeaCompletion(2)), null))
    }

    @Test
    fun worriesWhenTheUserIsNeeded() {
        for (stage in listOf(DevelopmentStage.Stalled, DevelopmentStage.Silent, DevelopmentStage.Blocked)) {
            assertEquals(MascotMood.Worried, mascotMood(at(stage), null))
        }
        assertEquals(MascotMood.Worried, mascotMood(draft, Delivery.Failed(SendFailure.Unknown)))
        assertEquals(MascotMood.Worried, mascotMood(draft.copy(unconfirmedSendAt = 1), null))
    }
}
