package com.offline.reminder

import android.app.AlarmManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.offline.reminder.data.ReminderDatabase
import com.offline.reminder.data.ReminderEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RebootRecoveryTest {
    @Test
    fun schedulesFutureReminderForRebootRecovery() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = System.currentTimeMillis()
        val reminder = ReminderEntity(
            id = 424242L,
            title = "Reboot recovery test",
            description = "Future alarm",
            scheduledAt = now + 10 * 60_000L,
            timezone = java.time.ZoneId.systemDefault().id,
            createdAt = now,
            updatedAt = now
        )
        runBlocking { ReminderDatabase.get(context).reminderDao().insert(reminder) }
        ReminderScheduler.schedule(context, reminder)
        val nextAlarm = context.getSystemService(AlarmManager::class.java).nextAlarmClock
        assertTrue("Future alarm clock was not scheduled", nextAlarm?.triggerTime ?: 0L >= reminder.scheduledAt)
    }
}
