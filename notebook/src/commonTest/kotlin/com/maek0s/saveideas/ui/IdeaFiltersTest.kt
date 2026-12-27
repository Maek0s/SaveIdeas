package com.maek0s.saveideas.ui

import com.maek0s.saveideas.domain.ProjectFilter
import kotlin.test.Test
import kotlin.test.assertEquals

class IdeaFiltersTest {
    @Test
    fun countsEveryFilterInUse() {
        assertEquals(0, IdeaFilters().count)
        assertEquals(1, IdeaFilters(project = ProjectFilter.Unassigned).count)
        assertEquals(
            4,
            IdeaFilters(favorites = true, unfinished = true, categoryId = "a", project = ProjectFilter.Only("b")).count,
        )
    }
}
