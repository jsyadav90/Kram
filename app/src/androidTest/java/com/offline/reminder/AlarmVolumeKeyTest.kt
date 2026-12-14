package com.offline.reminder

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmVolumeKeyTest {
    @Test
    fun volumeDownIsConsumedWhileAlarmScreenIsActive() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val reminderId = System.currentTimeMillis()
        val alarmIntent = Intent(context, AlarmPlaybackService::class.java).apply {
            putExtra("reminder_id", reminderId)
            putExtra("title", "Volume key test")
            putExtra("sound_enabled", true)
            putExtra("vibration_enabled", false)
            putExtra("snooze_minutes", 1)
        }
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val alarmVolumeBefore = audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
        val musicVolumeBefore = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        context.startForegroundService(alarmIntent)
        Thread.sleep(1_000)

        try {
            ActivityScenario.launch<AlarmActivity>(
                Intent(context, AlarmActivity::class.java).putExtra("reminder_id", reminderId)
            ).use { scenario ->
                scenario.onActivity { }
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_VOLUME_DOWN)
                InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(KeyEvent.KEYCODE_VOLUME_UP)
                Thread.sleep(500)
                val activityManager = context.getSystemService(ActivityManager::class.java)
                assertTrue(
                    "The alarm service stopped when volume-down was pressed",
                    activityManager.getRunningServices(20).any {
                        it.service.className == AlarmPlaybackService::class.java.name
                    }
                )
                assertEquals(
                    "Volume-down changed the alarm stream volume instead of silencing the alarm",
                    alarmVolumeBefore,
                    audioManager.getStreamVolume(AudioManager.STREAM_ALARM)
                )
                assertEquals(
                    "Volume keys changed the media stream while the alarm was active",
                    musicVolumeBefore,
                    audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
                )
            }
        } finally {
            AlarmPlaybackService.stop(context, reminderId)
            Thread.sleep(500)
        }
    }
}
