package com.maek0s.saveideas.reminder

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.maek0s.saveideas.MainActivity
import com.maek0s.saveideas.R
import com.maek0s.saveideas.domain.Idea

private const val CHANNEL_ID = "reminders"
private const val PREFERENCES = "reminder_alarms"
private const val SCHEDULED = "scheduled"

/** Keeps one AlarmManager alarm per idea with a pending reminder, matching the notebook contents. */
internal class ReminderAlarms(private val context: Context) {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    @Synchronized
    fun sync(ideas: List<Idea>) {
        val pending = ideas.filter { it.remindAt != null }.associate { it.id to it.remindAt!! }
        val previous = preferences.getStringSet(SCHEDULED, emptySet()).orEmpty()
        (previous - pending.keys).forEach { id -> alarms.cancel(alarmIntent(id)) }
        val now = System.currentTimeMillis()
        pending.forEach { (id, at) -> schedule(id, maxOf(at, now)) }
        preferences.edit().putStringSet(SCHEDULED, pending.keys).apply()
    }

    private fun schedule(id: String, at: Long) {
        val operation = alarmIntent(id)
        if (context.remindsOnTime()) {
            alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        } else {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, operation)
        }
    }

    private fun alarmIntent(id: String): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, ReminderReceiver::class.java).setData(reminderUri(id)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
}

internal fun reminderUri(id: String): Uri = Uri.parse("saveideas://reminder/$id")

internal fun showReminder(context: Context, idea: Idea) {
    val manager = context.getSystemService(NotificationManager::class.java)
    val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Recordatorios de ideas", NotificationManager.IMPORTANCE_DEFAULT),
        )
        Notification.Builder(context, CHANNEL_ID)
    } else {
        @Suppress("DEPRECATION")
        Notification.Builder(context)
    }
    val open = PendingIntent.getActivity(
        context, 0,
        MainActivity.openIdea(context, idea.id).setData(reminderUri(idea.id)),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )
    val notification = builder
        .setSmallIcon(R.drawable.notification_icon)
        .setContentTitle(idea.title)
        .setContentText(idea.details.ifBlank { "Retoma esta idea." })
        .setStyle(Notification.BigTextStyle().bigText(idea.details.ifBlank { "Retoma esta idea." }))
        .setContentIntent(open)
        .setAutoCancel(true)
        .build()
    manager.notify(idea.id.hashCode(), notification)
}

/** Whether Android lets the app show notifications; without the permission it does not. */
internal fun Context.showsNotifications(): Boolean =
    getSystemService(NotificationManager::class.java).areNotificationsEnabled()

/** Whether the reminders fire at their time. Since Android 14 they do not until the user allows it in the settings. */
internal fun Context.remindsOnTime(): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

internal fun Activity.openExactAlarmSettings() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.fromParts("package", packageName, null)))
}

/** Android stops showing the permission dialog after it is refused, but its settings are always there. */
internal fun Activity.openNotificationSettings() {
    val settings = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null))
    }
    startActivity(settings)
}

/** Asks for the notification permission (Android 13+) the first time the user sets a reminder. */
internal fun Activity.requestReminderPermission() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
    ) {
        requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
    }
}
