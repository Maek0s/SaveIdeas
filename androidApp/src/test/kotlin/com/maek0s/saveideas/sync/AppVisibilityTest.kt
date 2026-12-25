package com.maek0s.saveideas.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class AppVisibilityTest {
    /** Every value of [AppVisibility.visible] while [steps] run. */
    private fun seenDuring(steps: AppVisibility.() -> Unit): List<Boolean> {
        val seen = mutableListOf<Boolean>()
        runTest {
            val visibility = AppVisibility()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { visibility.visible.toList(seen) }
            visibility.steps()
        }
        return seen
    }

    @Test
    fun goingFromOneScreenToAnotherKeepsTheAppVisible() {
        val seen = seenDuring {
            started()
            // Android starts the new one before it stops the one below.
            started()
            stopped(rotating = false)
        }

        assertEquals(listOf(false, true), seen)
    }

    @Test
    fun theAppIsHiddenWithItsLastScreen() {
        val seen = seenDuring {
            started()
            started()
            stopped(rotating = false)
            stopped(rotating = false)
            started()
        }

        assertEquals(listOf(false, true, false, true), seen)
    }

    @Test
    fun rotatingDoesNotHideTheApp() {
        val seen = seenDuring {
            started()
            // The same screen stops before it starts again.
            stopped(rotating = true)
            started()
            stopped(rotating = false)
        }

        assertEquals(listOf(false, true, false), seen)
    }
}
