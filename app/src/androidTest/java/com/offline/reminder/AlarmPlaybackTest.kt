package com.offline.reminder

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmPlaybackTest {
    @Test
    fun simultaneousAlarmsAreTrackedAndCanBeStoppedIndependently() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val firstId = 999_001L
        val secondId = 999_002L
        val preferences = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
        try {
            listOf(firstId, secondId).forEachIndexed { index, id ->
                context.startForegroundService(
                    Intent(context, AlarmPlaybackService::class.java).apply {
                        putExtra("reminder_id", id)
                        putExtra("title", "Concurrent alarm ${index + 1}")
                        putExtra("sound_enabled", false)
                        putExtra("vibration_enabled", false)
                        putExtra("snooze_minutes", 1)
                    }
                )
                Thread.sleep(500)
            }

            val activeIds = preferences.getStringSet(
                AppPreferencesState.RINGING_REMINDER_IDS_KEY, emptySet()
            ).orEmpty()
            assertTrue(firstId.toString() in activeIds)
            assertTrue(secondId.toString() in activeIds)

            AlarmPlaybackService.stop(context, firstId)
            Thread.sleep(500)
            val remainingIds = preferences.getStringSet(
                AppPreferencesState.RINGING_REMINDER_IDS_KEY, emptySet()
            ).orEmpty()
            assertTrue(firstId.toString() !in remainingIds)
            assertTrue(secondId.toString() in remainingIds)
        } finally {
            AlarmPlaybackService.stop(context, firstId)
            AlarmPlaybackService.stop(context, secondId)
            Thread.sleep(500)
        }
    }

    @Test
    fun foregroundAlarmStartsUnderDnd() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val manager = context.getSystemService(NotificationManager::class.java)
        assertTrue("DND is not active", manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL)

        val intent = Intent(context, AlarmPlaybackService::class.java).apply {
            putExtra("reminder_id", 999L)
            putExtra("snooze_minutes", 10)
            putExtra("title", "DND Test")
            putExtra("description", "Sound and vibration test")
            putExtra("sound_enabled", true)
            putExtra("vibration_enabled", true)
        }
        context.startForegroundService(intent)
        Thread.sleep(1500)

        val activityManager = context.getSystemService(ActivityManager::class.java)
        val running = activityManager.getRunningServices(20).any { it.service.className == AlarmPlaybackService::class.java.name }
        assertTrue("Alarm foreground service is not running", running)

        Thread.sleep(10_000)
        AlarmPlaybackService.stop(context, 999L)
        Thread.sleep(500)
    }
}
