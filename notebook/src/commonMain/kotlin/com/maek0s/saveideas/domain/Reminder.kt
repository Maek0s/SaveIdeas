package com.maek0s.saveideas.domain

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

/**
 * Delays to be reminded of an idea "in X time". Only the [offered] ones can be chosen; the longer ones stay so that
 * notebooks that have them as the usual delay can still be read.
 */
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

    companion object {
        /** An idea waits a few days at most: later it is usually developed already. */
        val offered: List<ReminderPreset> get() = entries.filter { it.delayMillis <= ThreeDays.delayMillis }
    }
}

/** Whether the app is light or dark. */
@Serializable
enum class Appearance(val label: String) { System("Automática"), Light("Clara"), Dark("Oscura") }

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class NotebookSettings(
    val defaultReminder: ReminderPreset = ReminderPreset.OneDay,
    /** Titles the user wants at hand when dividing an idea. Stored only when there are, for earlier versions. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val sectionTitles: List<String> = emptyList(),
    /** Stored only when the user chooses one, for earlier versions. */
    @EncodeDefault(EncodeDefault.Mode.NEVER) val appearance: Appearance = Appearance.System,
) {
    /** [defaultReminder] or, if it was chosen when longer delays were offered, the longest one there is now. */
    val usualReminder: ReminderPreset get() = defaultReminder.takeIf { it in ReminderPreset.offered } ?: ReminderPreset.ThreeDays
}

/** Ideas whose reminder is due at [now], oldest first. */
fun dueReminders(ideas: List<Idea>, now: Long): List<Idea> =
    ideas.filter { it.remindAt != null && it.remindAt <= now }.sortedBy { it.remindAt }

/**
 * Ideas of [before] whose reminder was due at [now] and that a synchronization left without it in [after]. One that
 * was completed or deleted needs no reminder.
 */
internal fun remindersFiredElsewhere(before: List<Idea>, after: List<Idea>, now: Long): List<Idea> {
    val waiting = after.filter { it.remindAt == null && it.completion == null }.mapTo(mutableSetOf(), Idea::id)
    return dueReminders(before, now).filter { it.id in waiting }
}

/** The next moment a reminder must fire, or null when none is pending. */
fun nextReminderAt(ideas: List<Idea>): Long? = ideas.mapNotNull(Idea::remindAt).minOrNull()
