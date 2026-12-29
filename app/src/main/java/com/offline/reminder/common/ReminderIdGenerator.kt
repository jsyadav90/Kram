package com.offline.reminder.common

import com.offline.reminder.data.ReminderEntity

object ReminderIdGenerator {
    @Volatile
    private var lastGeneratedId: Long = 0L

    fun generate(
        existingReminders: Collection<ReminderEntity>,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val existingIds = existingReminders.mapTo(mutableSetOf()) { it.id }
        val epochComponent = nowMillis.coerceAtLeast(0L) * 1000L
        synchronized(this) {
            var candidate = maxOf(epochComponent, lastGeneratedId + 1L, 1L)
            while (candidate in existingIds) candidate++
            lastGeneratedId = candidate
            return candidate
        }
    }
}
