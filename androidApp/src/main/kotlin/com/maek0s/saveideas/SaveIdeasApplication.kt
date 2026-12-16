package com.maek0s.saveideas

import android.app.Application
import com.maek0s.saveideas.application.IdeaNotebook
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.infrastructure.JsonIdeaRepository
import com.maek0s.saveideas.reminder.ReminderAlarms
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import okio.Path.Companion.toOkioPath

class SaveIdeasApplication : Application() {
    val notebook by lazy { IdeaNotebook(JsonIdeaRepository(filesDir.toOkioPath())) }
    private val reminderAlarms by lazy { ReminderAlarms(this) }

    override fun onCreate() {
        super.onCreate()
        // Every saved change (from the app, the widget or a delivered reminder) reschedules the alarms.
        CoroutineScope(SupervisorJob() + Dispatchers.Default).launch {
            notebook.contents.filterNotNull().collect { syncReminders(it.ideas) }
        }
    }

    fun syncReminders(ideas: List<Idea>) = reminderAlarms.sync(ideas)
}
