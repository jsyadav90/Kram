package com.offline.reminder.common

import com.offline.reminder.data.ReminderEntity

data class ReminderEntityDraft(
    val title: String,
    val description: String,
    val scheduledAt: Long,
    val timezone: String,
    val dueAt: Long?,
    val alarmType: String,
    val notificationEnabled: Boolean,
    val soundEnabled: Boolean,
    val vibrationEnabled: Boolean,
    val ringtoneUri: String?,
    val priority: String,
    val recurrenceType: String,
    val interval: Int,
    val weekdays: String,
    val monthlyDay: Int,
    val monthlyDaySet: Boolean,
    val yearlyMonth: Int,
    val yearlyDay: Int,
    val yearlyDateSet: Boolean,
    val repeatUntil: Long?,
    val snoozeMinutes: Int,
    val maxOccurrences: Int? = null
)

object ReminderEntityFactory {
    fun build(
        draft: ReminderEntityDraft,
        existing: ReminderEntity?,
        existingReminders: Collection<ReminderEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): ReminderEntity {
        val skippedDates = existing?.takeIf {
            it.scheduledAt == draft.scheduledAt &&
                it.timezone == draft.timezone &&
                it.recurrenceType == draft.recurrenceType &&
                it.interval == draft.interval &&
                it.weekdays == draft.weekdays &&
                it.monthlyDay == draft.monthlyDay &&
                it.monthlyDaySet == draft.monthlyDaySet &&
                it.yearlyMonth == draft.yearlyMonth &&
                it.yearlyDay == draft.yearlyDay &&
                it.yearlyDateSet == draft.yearlyDateSet &&
                it.repeatUntil == draft.repeatUntil
        }?.skippedOccurrenceDates.orEmpty()

        val id = existing?.id ?: ReminderIdGenerator.generate(existingReminders, nowMillis)
        return ReminderEntity(
            id = id,
            title = draft.title.trim(),
            description = draft.description.trim(),
            scheduledAt = draft.scheduledAt,
            timezone = draft.timezone,
            dueAt = draft.dueAt,
            alarmType = draft.alarmType,
            notificationEnabled = draft.notificationEnabled,
            soundEnabled = draft.soundEnabled,
            vibrationEnabled = draft.vibrationEnabled,
            ringtoneUri = draft.ringtoneUri,
            priority = draft.priority,
            recurrenceType = draft.recurrenceType,
            interval = draft.interval,
            weekdays = draft.weekdays,
            skippedOccurrenceDates = skippedDates,
            monthlyDay = draft.monthlyDay,
            monthlyDaySet = draft.monthlyDaySet,
            yearlyMonth = draft.yearlyMonth,
            yearlyDay = draft.yearlyDay,
            yearlyDateSet = draft.yearlyDateSet,
            repeatUntil = draft.repeatUntil,
            maxOccurrences = existing?.maxOccurrences ?: draft.maxOccurrences,
            occurrenceCount = existing?.occurrenceCount ?: 0,
            snoozeMinutes = existing?.snoozeMinutes ?: draft.snoozeMinutes,
            snoozedUntil = existing?.snoozedUntil,
            snoozeCount = existing?.snoozeCount ?: 0,
            active = existing?.active ?: true,
            completed = existing?.completed ?: false,
            completedAt = existing?.completedAt,
            completedOccurrenceCount = existing?.completedOccurrenceCount ?: 0,
            dismissed = existing?.dismissed ?: false,
            createdAt = existing?.createdAt ?: nowMillis,
            updatedAt = nowMillis
        )
    }
}
