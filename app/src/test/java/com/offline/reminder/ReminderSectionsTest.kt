package com.offline.reminder

import com.offline.reminder.data.ReminderEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.ZoneId

class ReminderSectionsTest {
    private val zone = ZoneId.of("UTC")
    private val today = LocalDate.of(2026, 12, 11)
    private val now = today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()

    private fun reminder(
        id: Long,
        scheduledDate: LocalDate,
        dueAt: Long? = null,
        snoozedUntil: Long? = null,
        active: Boolean = true,
        completed: Boolean = false
    ) = ReminderEntity(
        id = id,
        title = "Reminder $id",
        scheduledAt = scheduledDate.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
        timezone = zone.id,
        dueAt = dueAt,
        snoozedUntil = snoozedUntil,
        active = active,
        completed = completed,
        createdAt = now,
        updatedAt = now
    )

    @Test
    fun groupsActiveRemindersWithoutCountingSnoozedAsTodayOrUpcoming() {
        val overdueDue = now - 1
        val reminders = listOf(
            reminder(1, today),
            reminder(2, today.plusDays(1)),
            reminder(3, today.plusDays(2)),
            reminder(4, today.plusDays(3)),
            reminder(9, today.plusDays(10)),
            reminder(5, today.plusDays(2), snoozedUntil = now + 60_000),
            reminder(6, today.minusDays(1), dueAt = overdueDue),
            reminder(7, today, dueAt = overdueDue, active = false),
            reminder(8, today, completed = true)
        )

        val sections = classifyReminders(reminders, now, zone)

        assertEquals(listOf(5L), sections.snoozed.map { it.id })
        assertEquals(listOf(1L), sections.today.map { it.id })
        assertEquals(listOf(2L), sections.tomorrow.map { it.id })
        assertEquals(listOf(3L, 4L, 9L), sections.upcoming.map { it.id })
        assertEquals(listOf(6L, 7L), sections.overdue.map { it.id })
    }

    @Test
    fun reminderWithoutDueDateIsNotOverdueWhenOnlyItsTriggerTimePassed() {
        val reminder = reminder(10, today.minusDays(1))

        val sections = classifyReminders(listOf(reminder), now, zone)

        assertEquals(emptyList<Long>(), sections.overdue.map { it.id })
        assertEquals(listOf(10L), sections.missed.map { it.id })
    }

    @Test
    fun reminderBecomesOverdueWhenItsDueDatePassesEvenIfTriggerIsLater() {
        val reminder = reminder(13, today.plusDays(2), dueAt = now - 1)

        val sections = classifyReminders(listOf(reminder), now, zone)

        assertEquals(listOf(13L), sections.overdue.map { it.id })
    }

    @Test
    fun automaticTimeoutSnoozesUntilLimitThenLeavesReminderMissedNotCompleted() {
        val reminder = reminder(16, today.minusDays(1)).copy(snoozeMinutes = 7, snoozeCount = 1)

        assertEquals(now + 7 * 60_000L, automaticSnoozeTime(reminder, 2, now))

        val exhausted = reminder.copy(snoozeCount = 2)
        assertNull(automaticSnoozeTime(exhausted, 2, now))
        assertFalse(exhausted.completed)
        assertEquals(listOf(exhausted.id), classifyReminders(listOf(exhausted), now, zone).missed.map { it.id })
    }

    @Test
    fun simultaneousRingingRemindersGetTheirOwnSectionInsteadOfOverdue() {
        val firstReminder = reminder(14, today.minusDays(1), dueAt = now - 1)
        val secondReminder = reminder(15, today.minusDays(1), dueAt = now - 1)
        val previousRingingIds = AppPreferencesState.ringingReminderIds.toList()
        try {
            AppPreferencesState.ringingReminderIds.clear()
            AppPreferencesState.ringingReminderIds.addAll(listOf(firstReminder.id, secondReminder.id))

            val sections = classifyReminders(listOf(firstReminder, secondReminder), now, zone)

            assertEquals(listOf(firstReminder.id, secondReminder.id), sections.ringing.map { it.id })
            assertEquals(emptyList<Long>(), sections.overdue.map { it.id })
        } finally {
            AppPreferencesState.ringingReminderIds.clear()
            AppPreferencesState.ringingReminderIds.addAll(previousRingingIds)
        }
    }

    @Test
    fun recurringReminderAppearsInTomorrowSection() {
        val reminder = ReminderEntity(
            id = 20,
            title = "Weekly tomorrow",
            scheduledAt = today.atTime(9, 0).atZone(zone).toInstant().toEpochMilli(),
            timezone = zone.id,
            recurrenceType = "WEEKLY",
            weekdays = "SATURDAY",
            interval = 1,
            createdAt = now,
            updatedAt = now
        )
        val sections = classifyReminders(listOf(reminder), today.atTime(8, 0).atZone(zone).toInstant().toEpochMilli(), zone)
        assertEquals(listOf(20L), sections.tomorrow.map { it.id })
    }

    @Test
    fun snoozedReminderWithPassedDueDateRemainsOverdue() {
        val reminder = reminder(1, today.minusDays(1), dueAt = now - 1, snoozedUntil = now + 60_000)

        val sections = classifyReminders(listOf(reminder), now, zone)

        assertEquals(listOf(1L), sections.snoozed.map { it.id })
        assertEquals(listOf(1L), sections.overdue.map { it.id })
    }

    @Test
    fun calendarIncludesPausedAndCompletedRemindersOnTheirScheduledDate() {
        val paused = reminder(11, today, active = false)
        val completed = reminder(12, today, active = false, completed = true)
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val occurrences = listOf(paused, completed).flatMap {
            calendarOccurrencesInRange(it, start, end)
        }

        assertEquals(listOf(paused.scheduledAt, completed.scheduledAt).sorted(), occurrences.sorted())
    }

    @Test
    fun sortsByNextTriggerAndPlacesCompletedRemindersLast() {
        val later = reminder(21, today.plusDays(3))
        val snoozed = reminder(22, today).copy(snoozedUntil = later.scheduledAt - 60_000)
        val earlier = reminder(23, today.plusDays(1))
        val completed = reminder(24, today.minusDays(1), active = false, completed = true)

        val sorted = sortRemindersByNextTrigger(listOf(later, snoozed, completed, earlier))

        assertEquals(listOf(23L, 22L, 21L, 24L), sorted.map { it.id })
    }

    @Test
    fun homeAllFilterHidesCompletedButKeepsPausedReminders() {
        val active = reminder(31, today)
        val paused = reminder(32, today, active = false)
        val completed = reminder(33, today, completed = true)

        val filtered = filterReminders(listOf(active, paused, completed), "All", now, emptySet())

        assertEquals(listOf(active.id, paused.id), filtered.map { it.id })
    }

    @Test
    fun homeCompletedFilterShowsOnlyCompletedReminders() {
        val active = reminder(34, today)
        val completed = reminder(35, today, completed = true)
        val paused = reminder(36, today, active = false)

        val filtered = filterReminders(listOf(active, completed, paused), "Completed", now, emptySet())

        assertEquals(listOf(completed.id), filtered.map { it.id })
    }

    @Test
    fun homeCountdownShowsSecondsUnderOneMinute() {
        val reminder = reminder(37, today).copy(scheduledAt = now + 59_000L)

        assertEquals("59 sec.", homeCountdownLabel(reminder, now))
        assertEquals("1 sec.", homeCountdownLabel(reminder.copy(scheduledAt = now + 1L), now))
    }

    @Test
    fun homeCountdownKeepsMinutesAtOneMinuteOrMore() {
        val reminder = reminder(38, today).copy(scheduledAt = now + 60_000L)

        assertEquals("1 m.", homeCountdownLabel(reminder, now))
    }

    @Test
    fun homeWeekEndsOnSaturdayWhenWeekStartsSunday() {
        assertEquals(
            LocalDate.of(2026, 12, 12),
            homeWeekEndDate(LocalDate.of(2026, 12, 11), DayOfWeek.SUNDAY)
        )
    }

    @Test
    fun homeWeekEndsOnSundayWhenWeekStartsMonday() {
        assertEquals(
            LocalDate.of(2026, 12, 13),
            homeWeekEndDate(LocalDate.of(2026, 12, 11), DayOfWeek.MONDAY)
        )
    }

    @Test
    fun homeWeekEndIsTodayWhenTodayIsTheLastDayOfTheSelectedWeek() {
        assertEquals(
            LocalDate.of(2026, 12, 12),
            homeWeekEndDate(LocalDate.of(2026, 12, 12), DayOfWeek.SUNDAY)
        )
    }
}