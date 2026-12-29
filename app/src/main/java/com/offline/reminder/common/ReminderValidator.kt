package com.offline.reminder.common

import com.offline.reminder.data.ReminderEntity
import java.time.ZonedDateTime

data class ReminderValidationResult(
    val titleError: Boolean = false,
    val descriptionError: Boolean = false,
    val intervalError: Boolean = false,
    val timeError: Boolean = false,
    val dueError: Boolean = false,
    val weekdayError: Boolean = false,
    val repeatEndError: Boolean = false,
    val duplicateError: Boolean = false
) {
    val isValid: Boolean
        get() = !titleError && !descriptionError && !intervalError && !timeError &&
            !dueError && !weekdayError && !repeatEndError && !duplicateError
}

data class ReminderValidationInput(
    val title: String,
    val description: String,
    val scheduledAt: ZonedDateTime,
    val dueAt: ZonedDateTime?,
    val recurrenceType: String,
    val customRepeatUnit: String?,
    val intervalText: String,
    val selectedWeekdays: Set<String>,
    val repeatUntil: Long?,
    val existingReminders: Collection<ReminderEntity> = emptyList(),
    val existingReminderId: Long? = null,
    val nowMillis: Long = System.currentTimeMillis()
)

object ReminderValidator {
    const val MAX_TITLE_LENGTH = 120
    const val MAX_DESCRIPTION_LENGTH = 4000

    fun validateRequiredTitle(title: String): Boolean =
        title.isBlank()

    fun validateTitleLength(title: String): Boolean =
        title.length > MAX_TITLE_LENGTH

    fun validateDescriptionLength(description: String): Boolean =
        description.length > MAX_DESCRIPTION_LENGTH

    fun validateFutureSchedule(scheduledMillis: Long, nowMillis: Long): Boolean =
        scheduledMillis > nowMillis

    fun validateDueDate(dueMillis: Long?, scheduledMillis: Long): Boolean =
        dueMillis != null && dueMillis < scheduledMillis

    fun validateRepeatInterval(recurrenceType: String, intervalText: String): Boolean {
        if (recurrenceType != "CUSTOM") return false
        val interval = intervalText.toIntOrNull()
        return interval == null || interval !in 1..365
    }

    fun validateWeekdaySelection(
        recurrenceType: String,
        customRepeatUnit: String?,
        selectedWeekdays: Set<String>
    ): Boolean {
        val isWeekly = recurrenceType == "WEEKLY" ||
            (recurrenceType == "CUSTOM" && customRepeatUnit == "WEEKS")
        return isWeekly && selectedWeekdays.isEmpty()
    }

    fun validateRepeatEnd(repeatUntil: Long?, scheduledAt: ZonedDateTime): Boolean =
        repeatUntil != null &&
            java.time.Instant.ofEpochMilli(repeatUntil)
                .atZone(scheduledAt.zone)
                .toLocalDate()
                .isBefore(scheduledAt.toLocalDate())

    fun isDuplicate(
        existingReminders: Collection<ReminderEntity>,
        existingReminderId: Long?,
        title: String,
        scheduledMillis: Long
    ): Boolean = existingReminders.any { existing ->
        existing.id != existingReminderId &&
            existing.active &&
            !existing.completed &&
            existing.title.equals(title.trim(), ignoreCase = true) &&
            Math.floorDiv(existing.scheduledAt, 60_000L) ==
            Math.floorDiv(scheduledMillis, 60_000L)
    }

    fun validate(input: ReminderValidationInput): ReminderValidationResult {
        val normalizedTitle = input.title.trim()
        val scheduledMillis = input.scheduledAt.toInstant().toEpochMilli()
        val dueMillis = input.dueAt?.toInstant()?.toEpochMilli()
        val intervalError = validateRepeatInterval(input.recurrenceType, input.intervalText)
        val titleLengthError = validateTitleLength(normalizedTitle)
        val descriptionLengthError = validateDescriptionLength(input.description)

        return ReminderValidationResult(
            titleError = validateRequiredTitle(input.title) || titleLengthError,
            descriptionError = descriptionLengthError,
            intervalError = intervalError,
            timeError = !validateFutureSchedule(scheduledMillis, input.nowMillis),
            dueError = validateDueDate(dueMillis, scheduledMillis),
            weekdayError = validateWeekdaySelection(
                input.recurrenceType,
                input.customRepeatUnit,
                input.selectedWeekdays
            ),
            repeatEndError = validateRepeatEnd(input.repeatUntil, input.scheduledAt),
            duplicateError = isDuplicate(
                input.existingReminders,
                input.existingReminderId,
                normalizedTitle,
                scheduledMillis
            )
        )
    }
}
