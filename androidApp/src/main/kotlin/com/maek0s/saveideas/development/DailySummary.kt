package com.maek0s.saveideas.development

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.maek0s.saveideas.SaveIdeasApplication
import com.maek0s.saveideas.application.runUnattended
import com.maek0s.saveideas.domain.Idea
import com.maek0s.saveideas.domain.needsUser
import java.util.Calendar
import java.util.TimeZone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

private const val PREFERENCES = "daily_summary"
private const val NEXT = "next"
private const val SUMMARY_HOUR = 9

/** How late the system may deliver the alarm before it is taken for lost. */
private const val DELAY_MARGIN = 3_600_000L

/** The first nine in the morning after [now]. */
internal fun nextMorning(now: Long, zone: TimeZone = TimeZone.getDefault()): Long = Calendar.getInstance(zone).run {
    timeInMillis = now
    set(Calendar.HOUR_OF_DAY, SUMMARY_HOUR)
    set(Calendar.MINUTE, 0)
    set(Calendar.SECOND, 0)
    set(Calendar.MILLISECOND, 0)
    if (timeInMillis <= now) add(Calendar.DAY_OF_MONTH, 1)
    timeInMillis
}

/** Keeps one alarm for the next morning while something waits for the user, and none otherwise. */
internal class DailySummary(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun sync(ideas: List<Idea>) {
        val alarm = PendingIntent.getBroadcast(
            context, 0, Intent(context, DailySummaryReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        if (ideas.none(Idea::needsUser)) {
            alarms.cancel(alarm)
            preferences.edit().remove(NEXT).apply()
            return
        }
        val now = System.currentTimeMillis()
        // One that is only late must not move to the next day.
        val next = preferences.getLong(NEXT, 0).takeIf { it > now - DELAY_MARGIN } ?: nextMorning(now)
        preferences.edit().putLong(NEXT, next).apply()
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, alarm)
    }

    /** The alarm went off: the next one is for another day. */
    @Synchronized
    fun delivered() = preferences.edit().remove(NEXT).apply()
}

class DailySummaryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as SaveIdeasApplication
        val result = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                runUnattended { app.showDailySummary() }
            } finally {
                result.finish()
            }
        }
    }
}
