package com.maek0s.saveideas.development

import java.util.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class DailySummaryTest {
    private val madrid = TimeZone.getTimeZone("Europe/Madrid")
    private fun next(date: String) = Instant.fromEpochMilliseconds(nextMorning(Instant.parse(date).toEpochMilliseconds(), madrid)).toString()

    @Test
    fun isAtNineInTheMorning() {
        assertEquals("2026-12-27T08:00:00Z", next("2026-12-27T07:59:59Z"))
        assertEquals("2026-12-28T08:00:00Z", next("2026-12-27T08:00:00Z"))
        assertEquals("2027-01-01T08:00:00Z", next("2026-12-31T22:30:00Z"))
    }

    @Test
    fun keepsTheHourWhenTheClocksChange() {
        assertEquals("2027-03-28T07:00:00Z", next("2027-03-27T12:00:00Z"))
    }
}
