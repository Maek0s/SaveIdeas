package com.maek0s.saveideas.domain

import kotlinx.serialization.Serializable

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/** Delays offered when the user asks to be reminded of an idea "in X time". */
@Serializable
enum class ReminderPreset(val label: String, val delayMillis: Long) {
    ThirtyMinutes("30 minutos", 30 * MINUTE),
    OneHour("1 hora", HOUR),
    ThreeHours("3 horas", 3 * HOUR),
    OneDay("1 día", DAY),
    ThreeDays("3 días", 3 * DAY),
    OneWeek("1 semana", 7 * DAY),
    OneMonth("1 mes", 30 * DAY);

    fun from(now: Long): Long = now + delayMillis
}

@Serializable
data class NotebookSettings(
    val defaultReminder: ReminderPreset = ReminderPreset.OneDay,
)

/** Ideas whose reminder is due at [now], oldest first. */
fun dueReminders(ideas: List<Idea>, now: Long): List<Idea> =
    ideas.filter { it.remindAt != null && it.remindAt <= now }.sortedBy { it.remindAt }

/** The next moment a reminder must fire, or null when none is pending. */
fun nextReminderAt(ideas: List<Idea>): Long? = ideas.mapNotNull(Idea::remindAt).minOrNull()
