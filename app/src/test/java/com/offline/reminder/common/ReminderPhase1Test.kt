package com.offline.reminder.common

import com.offline.reminder.data.ReminderEntity
import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class ReminderPhase1Test {
    private fun reminder(
        id: Long = 1L,
        title: String = "Meeting",
        scheduledAt: Long = 2_000_000_000_000L
    ) = ReminderEntity(
        id = id,
        title = title,
        description = "",
        scheduledAt = scheduledAt,
        timezone = "UTC",
        createdAt = 1L,
        updatedAt = 1L
    )

    @Test
    fun futureScheduleAndDueDateValidationAreShared() {
        assertTrue(ReminderValidator.validateFutureSchedule(2_001L, 2_000L))
        assertFalse(ReminderValidator.validateFutureSchedule(2_000L, 2_000L))
        assertTrue(ReminderValidator.validateDueDate(1_999L, 2_000L))
        assertFalse(ReminderValidator.validateDueDate(2_001L, 2_000L))
    }

    @Test
    fun duplicateDetectionUsesTitleAndMinuteSchedule() {
        val existing = reminder(scheduledAt = 2_000_000_000_123L)

        assertTrue(
            ReminderValidator.isDuplicate(
                listOf(existing),
                existingReminderId = null,
                title = "meeting",
                scheduledMillis = 2_000_000_030_123L
            )
        )
        assertFalse(
            ReminderValidator.isDuplicate(
                listOf(existing),
                existingReminderId = existing.id,
                title = "meeting",
                scheduledMillis = existing.scheduledAt
            )
        )
    }

    @Test
    fun weeklyCustomAndRepeatIntervalRulesArePreserved() {
        assertTrue(ReminderValidator.validateWeekdaySelection("WEEKLY", null, emptySet()))
        assertTrue(
            ReminderValidator.validateWeekdaySelection(
                "CUSTOM",
                "WEEKS",
                emptySet()
            )
        )
        assertFalse(ReminderValidator.validateWeekdaySelection("DAILY", null, emptySet()))
        assertTrue(ReminderValidator.validateRepeatInterval("CUSTOM", "366"))
        assertFalse(ReminderValidator.validateRepeatInterval("DAILY", "365"))
    }

    @Test
    fun titleAndDescriptionLengthLimitsAreEnforced() {
        assertTrue(ReminderValidator.validateTitleLength("x".repeat(121)))
        assertFalse(ReminderValidator.validateTitleLength("x".repeat(120)))
        assertTrue(ReminderValidator.validateDescriptionLength("x".repeat(4001)))
        assertFalse(ReminderValidator.validateDescriptionLength("x".repeat(4000)))
    }

    @Test
    fun repeatEndCannotBeBeforeFirstReminder() {
        val scheduled = java.time.ZonedDateTime.of(
            2026,
            12,
            20,
            9,
            0,
            0,
            0,
            ZoneId.of("UTC")
        )
        val repeatUntil = java.time.ZonedDateTime.of(
            2026,
            12,
            19,
            23,
            59,
            0,
            0,
            ZoneId.of("UTC")
        ).toInstant().toEpochMilli()

        assertTrue(ReminderValidator.validateRepeatEnd(repeatUntil, scheduled))
    }

    @Test
    fun idGeneratorAvoidsExistingIdsAndKeepsLongType() {
        val existing = reminder(id = 2_000_000_000_000L)
        val generated = ReminderIdGenerator.generate(
            listOf(existing),
            nowMillis = 2_000_000_000L
        )

        assertTrue(generated != existing.id)
        assertTrue(generated > 0L)
    }

    @Test
    fun entityFactoryPreservesEditMetadata() {
        val existing = reminder(id = 44L).copy(
            recurrenceType = "WEEKLY",
            interval = 2,
            weekdays = "MONDAY",
            occurrenceCount = 3,
            snoozeMinutes = 15,
            snoozedUntil = 9_000L,
            snoozeCount = 2
        )
        val draft = ReminderEntityDraft(
            title = "  Meeting  ",
            description = "  Discuss plan  ",
            scheduledAt = existing.scheduledAt,
            timezone = existing.timezone,
            dueAt = null,
            alarmType = "LOUD_ALARM",
            notificationEnabled = true,
            soundEnabled = true,
            vibrationEnabled = true,
            ringtoneUri = null,
            priority = "HIGH",
            recurrenceType = "WEEKLY",
            interval = 2,
            weekdays = "MONDAY",
            monthlyDay = 1,
            monthlyDaySet = false,
            yearlyMonth = 1,
            yearlyDay = 1,
            yearlyDateSet = false,
            repeatUntil = null,
            snoozeMinutes = 10
        )

        val built = ReminderEntityFactory.build(
            draft,
            existing,
            listOf(existing),
            nowMillis = 10_000L
        )

        assertEquals(existing.id, built.id)
        assertEquals("Meeting", built.title)
        assertEquals("Discuss plan", built.description)
        assertEquals(existing.occurrenceCount, built.occurrenceCount)
        assertEquals(existing.snoozeMinutes, built.snoozeMinutes)
        assertEquals(existing.snoozedUntil, built.snoozedUntil)
        assertEquals(existing.snoozeCount, built.snoozeCount)
    }

    @Test
    fun pendingIntentRequestCodesRemainDistinctForNearbyIds() {
        val first = ReminderPendingIntentIds.alarmRequestCode(1001L)
        val second = ReminderPendingIntentIds.alarmRequestCode(1002L)
        val third = ReminderPendingIntentIds.alarmActivityRequestCode(1001L)

        assertNotEquals(first, second)
        assertNotEquals(first, third)
    }
}
