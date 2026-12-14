package com.offline.reminder

import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.offline.reminder.data.ReminderDatabase
import com.offline.reminder.data.ReminderEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AutoSnoozeReceiverTest {
    @Test
    fun timedOutAlarmSnoozesUntilLimitAndThenRemainsIncomplete() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = System.currentTimeMillis()
        val snoozingId = now
        val exhaustedId = now + 1
        val preferences = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        val oldLimit = preferences.getInt("snooze_limit", 5)
        val dao = ReminderDatabase.get(context).reminderDao()
        val snoozing = testReminder(snoozingId, now, snoozeCount = 1)
        val exhausted = testReminder(exhaustedId, now, snoozeCount = 2)

        try {
            preferences.edit().putInt("snooze_limit", 2).apply()
            runBlocking {
                dao.insert(snoozing)
                dao.insert(exhausted)
            }
            AppPreferencesState.addRingingReminder(context, snoozingId, now - 1)
            AppPreferencesState.addRingingReminder(context, exhaustedId, now - 1)
            listOf(snoozingId, exhaustedId).forEach { id ->
                context.sendBroadcast(
                    Intent(context, SnoozeReceiver::class.java).apply {
                        putExtra("reminder_id", id)
                        putExtra("automatic", true)
                    }
                )
            }
            Thread.sleep(2_000)

            val savedSnoozing = runBlocking { dao.getById(snoozingId) }!!
            val savedExhausted = runBlocking { dao.getById(exhaustedId) }!!
            assertEquals(2, savedSnoozing.snoozeCount)
            assertTrue(savedSnoozing.snoozedUntil!! > System.currentTimeMillis())
            assertEquals(2, savedExhausted.snoozeCount)
            assertNull(savedExhausted.snoozedUntil)
            assertFalse(savedExhausted.completed)
        } finally {
            AlarmPlaybackService.stop(context, snoozingId)
            AlarmPlaybackService.stop(context, exhaustedId)
            runBlocking {
                dao.getById(snoozingId)?.let { dao.delete(it) }
                dao.getById(exhaustedId)?.let { dao.delete(it) }
            }
            preferences.edit().putInt("snooze_limit", oldLimit).apply()
            Thread.sleep(500)
        }
    }

    private fun testReminder(id: Long, now: Long, snoozeCount: Int) = ReminderEntity(
        id = id,
        title = "Auto-snooze test",
        scheduledAt = now - 60_000L,
        timezone = java.time.ZoneId.systemDefault().id,
        snoozeMinutes = 1,
        snoozeCount = snoozeCount,
        createdAt = now,
        updatedAt = now
    )
}
