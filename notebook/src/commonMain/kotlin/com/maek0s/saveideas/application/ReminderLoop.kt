package com.maek0s.saveideas.application

import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.dueReminders
import com.maek0s.saveideas.domain.nextReminderAt
import kotlin.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

// Wake up at least this often so a suspended computer does not delay a reminder for the whole sleep.
private const val MAX_WAIT = 60_000L

/**
 * Delivers reminders while this process runs: waits for the next one, calls [notify] for each due idea and
 * marks them as delivered. Used where the platform has no alarm service of its own (desktop).
 */
suspend fun deliverReminders(
    notebook: IdeaNotebook,
    now: () -> Long = { Clock.System.now().toEpochMilliseconds() },
    notify: suspend (Idea) -> Unit,
) {
    notebook.contents.filterNotNull().collectLatest { contents ->
        val next = nextReminderAt(contents.ideas) ?: return@collectLatest
        while (now() < next) delay((next - now()).coerceAtMost(MAX_WAIT))
        val due = dueReminders(contents.ideas, now())
        due.forEach { notify(it) }
        // Saving emits new contents, which restarts this block with the following reminder.
        notebook.completeReminders(due.map(Idea::id))
    }
}

/**
 * Runs [work] that has no screen to report to, such as delivering a reminder. An unreadable notebook, a failed
 * save or any other failure ends it quietly; the app shows the problem the next time it is opened.
 */
suspend fun runUnattended(work: suspend () -> Unit) {
    try {
        work()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        // The failure is not logged: its message can include the text of the ideas.
    }
}
