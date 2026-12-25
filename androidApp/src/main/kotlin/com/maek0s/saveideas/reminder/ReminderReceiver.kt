package com.maek0s.saveideas.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.maek0s.saveideas.SaveIdeasApplication
import com.maek0s.saveideas.application.runUnattended
import com.maek0s.saveideas.domain.dueReminders
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Fires when a reminder alarm goes off: shows every due reminder and marks it as delivered. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SaveIdeasApplication
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                runUnattended {
                    val due = dueReminders(app.notebook.load().ideas, System.currentTimeMillis())
                    due.forEach { showReminder(context, it) }
                    if (due.isNotEmpty()) app.notebook.completeReminders(due.map { it.id })
                }
            } finally {
                result.finish()
            }
        }
    }
}

/** Alarms are lost on reboot and app updates; reloading the notebook schedules them again. */
class ReminderRestoreReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SaveIdeasApplication
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                runUnattended { app.syncReminders(app.notebook.load().ideas) }
            } finally {
                result.finish()
            }
        }
    }
}
