package com.maek0s.saveideas

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.IdeaProject
import com.maek0s.saveideas.domain.NotebookSettings
import com.maek0s.saveideas.domain.ProjectGroup
import com.maek0s.saveideas.domain.ReminderPreset
import com.maek0s.saveideas.domain.groupByProject
import kotlin.test.Test
import kotlin.test.assertEquals

class ReminderAndGroupingTest {
    private fun idea(id: String, projectId: String? = null) =
        Idea(id, id, "", favorite = false, createdAt = 0, updatedAt = 0, projectId = projectId)

    @Test
    fun noReminderIsOfferedBeyondThreeDays() {
        assertEquals(
            listOf("30 minutos", "1 hora", "3 horas", "1 día", "3 días"),
            ReminderPreset.offered.map { it.label },
        )
    }

    @Test
    fun aLongUsualDelayChosenBeforeBecomesTheLongestOffered() {
        assertEquals(ReminderPreset.ThreeDays, NotebookSettings(ReminderPreset.OneWeek).usualReminder)
        assertEquals(ReminderPreset.ThreeDays, NotebookSettings(ReminderPreset.OneMonth).usualReminder)
        assertEquals(ReminderPreset.OneHour, NotebookSettings(ReminderPreset.OneHour).usualReminder)
    }

    @Test
    fun ideasAreGroupedUnderTheirProjectAndThoseWithoutOneGoLast() {
        val first = IdeaProject("p1", "Recetario")
        val empty = IdeaProject("p2", "Vacío")
        val second = IdeaProject("p3", "Viaje")
        val ideas = listOf(idea("a", "p3"), idea("b"), idea("c", "p1"), idea("d", "p3"), idea("e", "deleted"))

        assertEquals(
            listOf(
                ProjectGroup(first, listOf(ideas[2])),
                ProjectGroup(second, listOf(ideas[0], ideas[3])),
                ProjectGroup(null, listOf(ideas[1], ideas[4])),
            ),
            groupByProject(ideas, listOf(first, empty, second)),
        )
        assertEquals(emptyList(), groupByProject(emptyList(), listOf(first)))
    }
}
