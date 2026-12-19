package com.offline.reminder

import com.offline.reminder.backup.nextScheduledTime
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Test

class BackupScheduleTest {
    @Test
    fun dailyScheduleMovesToTomorrowWhenTodaysTimeHasPassed() {
        val now = ZonedDateTime.parse("2026-03-10T10:00:00Z")

        assertEquals(
            ZonedDateTime.parse("2026-03-11T09:00:00Z"),
            nextScheduledTime(now, "DAILY", 9, 0, 1, 1)
        )
    }

    @Test
    fun weeklyScheduleUsesTheNextSelectedWeekday() {
        val now = ZonedDateTime.parse("2026-03-10T08:00:00Z")

        assertEquals(
            ZonedDateTime.parse("2026-03-16T09:00:00Z"),
            nextScheduledTime(now, "WEEKLY", 9, 0, 1, 1)
        )
    }

    @Test
    fun monthlyScheduleUsesMonthEndWhenSelectedDateDoesNotExist() {
        val now = ZonedDateTime.parse("2026-02-01T08:00:00Z")

        assertEquals(
            ZonedDateTime.parse("2026-02-28T09:00:00Z"),
            nextScheduledTime(now, "MONTHLY", 9, 0, 1, 31)
        )
    }

    @Test
    fun monthlyScheduleMovesToNextMonthWhenTodaysTimeHasPassed() {
        val now = ZonedDateTime.parse("2026-03-31T10:00:00Z")

        assertEquals(
            ZonedDateTime.parse("2026-04-30T09:00:00Z"),
            nextScheduledTime(now, "MONTHLY", 9, 0, 1, 31)
        )
    }
}
