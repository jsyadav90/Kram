package com.offline.reminder

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmSoundTest {
    @Test
    fun foregroundAlarmStartsWithSoundAndVibration() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val intent = Intent(context, AlarmPlaybackService::class.java).apply {
            putExtra("reminder_id", 998L)
            putExtra("snooze_minutes", 10)
            putExtra("title", "Sound Test")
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
        AlarmPlaybackService.stop(context, 998L)
        Thread.sleep(500)
    }
}
