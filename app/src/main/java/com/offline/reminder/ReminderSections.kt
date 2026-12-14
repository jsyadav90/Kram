package com.offline.reminder

import com.offline.reminder.data.ReminderEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal data class ReminderSections(
    val ringing: List<ReminderEntity>,
    val snoozed: List<ReminderEntity>,
    val today: List<ReminderEntity>,
    val tomorrow: List<ReminderEntity>,
    val upcoming: List<ReminderEntity>,
    val overdue: List<ReminderEntity>,
    val missed: List<ReminderEntity>
)

internal fun classifyReminders(
    reminders: List<ReminderEntity>,
    nowMillis: Long = System.currentTimeMillis(),
    zone: ZoneId = ZoneId.systemDefault()
): ReminderSections {
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli()
    val tomorrowStart = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
    val dayAfterTomorrowStart = today.plusDays(2).atStartOfDay(zone).toInstant().toEpochMilli()
    val ringingIds = AppPreferencesState.ringingReminderIds.toSet()
    val ringing = reminders.filter { it.id in ringingIds && !it.completed }
    val active = reminders.filter { it.active && !it.completed && it.id !in ringingIds }
    val notCurrentlySnoozed: (ReminderEntity) -> Boolean =
        { it.snoozedUntil?.let { snoozedUntil -> snoozedUntil > nowMillis } != true }

    return ReminderSections(
        ringing = ringing,
        snoozed = active.filter { it.snoozedUntil?.let { snoozedUntil -> snoozedUntil > nowMillis } == true },
        today = active.filter {
            notCurrentlySnoozed(it) && it.scheduledAt >= nowMillis &&
                RecurrenceEngine.occurrencesInRange(it, todayStart, tomorrowStart).isNotEmpty()
        },
        tomorrow = active.filter { notCurrentlySnoozed(it) && RecurrenceEngine.occurrencesInRange(it, tomorrowStart, dayAfterTomorrowStart).isNotEmpty() },
        upcoming = active.filter {
            notCurrentlySnoozed(it) && it.scheduledAt >= dayAfterTomorrowStart
        },
        overdue = reminders.filter {
            it.id !in ringingIds && !it.completed && it.dueAt?.let { dueAt -> dueAt < nowMillis } == true
        },
        missed = reminders.filter {
            it.id !in ringingIds && it.active && !it.completed &&
                it.dueAt?.let { dueAt -> dueAt < nowMillis } != true &&
                (it.snoozedUntil ?: it.scheduledAt) < nowMillis
        }
    )
}

internal fun calendarOccurrencesInRange(
    reminder: ReminderEntity,
    rangeStart: Long,
    rangeEnd: Long
): List<Long> = RecurrenceEngine.occurrencesInRange(reminder.copy(active = true), rangeStart, rangeEnd)

internal fun sortRemindersByNextTrigger(reminders: List<ReminderEntity>): List<ReminderEntity> =
    reminders.sortedWith(
        compareBy<ReminderEntity> { it.completed }
            .thenBy { it.snoozedUntil ?: it.scheduledAt }
            .thenBy { it.id }
    )