package com.offline.reminder

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class ReminderDateDefaultsTest {
    private val zone = ZoneId.of("UTC")

    @Test
    fun defaultTimeIsInTheFutureForTodayAndUnselectedDate() {
        val now = ZonedDateTime.of(2026, 12, 13, 10, 4, 37, 0, zone)

        assertEquals(now.plusMinutes(5).withSecond(0).withNano(0), defaultReminderDateTime(now, null))
        assertEquals(now.plusMinutes(5).withSecond(0).withNano(0), defaultReminderDateTime(now, now.toLocalDate()))
    }

    @Test
    fun futureCalendarDateDefaultsToNineAm() {
        val now = ZonedDateTime.of(2026, 12, 13, 10, 4, 37, 0, zone)
        val selected = LocalDate.of(2026, 12, 20)

        assertEquals(selected.atTime(LocalTime.of(9, 0)).atZone(zone), defaultReminderDateTime(now, selected))
    }

    @Test
    fun reminderDateTimeUsesTodayAndTomorrowLabels() {
        val previousZone = TimeZone.getDefault()
        val previous24Hour = AppPreferencesState.use24Hour.value
        val previousPattern = AppPreferencesState.datePattern.value
        try {
            TimeZone.setDefault(TimeZone.getTimeZone(zone))
            AppPreferencesState.use24Hour.value = true
            AppPreferencesState.datePattern.value = "MMM d, yyyy"
            val today = LocalDate.now(zone)

            assertEquals(
                "Today · 15:30",
                formatReminderDateTime(today.atTime(15, 30).atZone(zone).toInstant().toEpochMilli())
            )
            assertEquals(
                "Tomorrow · 09:05",
                formatReminderDateTime(today.plusDays(1).atTime(9, 5).atZone(zone).toInstant().toEpochMilli())
            )
        } finally {
            TimeZone.setDefault(previousZone)
            AppPreferencesState.use24Hour.value = previous24Hour
            AppPreferencesState.datePattern.value = previousPattern
        }
    }
}
