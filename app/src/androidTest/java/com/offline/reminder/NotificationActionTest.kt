package com.offline.reminder

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.rule.GrantPermissionRule
import com.offline.reminder.data.ReminderDatabase
import com.offline.reminder.data.ReminderEntity
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotificationActionTest {
    @get:Rule
    val permissionRule: GrantPermissionRule = GrantPermissionRule.grant(Manifest.permission.POST_NOTIFICATIONS)

    @Test
    fun notificationHasTapSnoozeStopAndSwipeSnooze() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = System.currentTimeMillis()
        val reminder = ReminderEntity(
            id = 737373L,
            title = "Notification action test",
            description = "Test",
            scheduledAt = now - 1_000L,
            timezone = java.time.ZoneId.systemDefault().id,
            notificationEnabled = true,
            alarmType = "NOTIFICATION",
            createdAt = now,
            updatedAt = now
        )
        runBlocking { ReminderDatabase.get(context).reminderDao().insert(reminder) }
        context.sendBroadcast(Intent(context, ReminderReceiver::class.java).putExtra("reminder_id", reminder.id))
        Thread.sleep(1_500)

        val manager = context.getSystemService(NotificationManager::class.java)
        val notification = manager.activeNotifications.firstOrNull { it.id == reminder.id.toInt() }?.notification
        assertNotNull("Reminder notification was not posted", notification)
        assertNotNull("Notification tap intent is missing", notification!!.contentIntent)
        assertNotNull("Notification swipe snooze intent is missing", notification.deleteIntent)
        assertEquals("Notification actions should contain Snooze and Stop", 2, notification.actions?.size)
        assertTrue(notification.actions?.any { it.title == "Snooze" } == true)
        assertTrue(notification.actions?.any { it.title == "Stop" } == true)
    }

    @Test
    fun stopReceiverCompletesReminder() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val now = System.currentTimeMillis()
        val reminder = ReminderEntity(
            id = 737374L,
            title = "Stop action test",
            scheduledAt = now - 1_000L,
            timezone = java.time.ZoneId.systemDefault().id,
            createdAt = now,
            updatedAt = now
        )
        runBlocking { ReminderDatabase.get(context).reminderDao().insert(reminder) }
        context.sendBroadcast(Intent(context, StopReceiver::class.java).putExtra("reminder_id", reminder.id))
        Thread.sleep(1_000)
        val saved = runBlocking { ReminderDatabase.get(context).reminderDao().getById(reminder.id) }
        assertTrue("Stop receiver did not complete reminder", saved?.completed == true)
    }
}
