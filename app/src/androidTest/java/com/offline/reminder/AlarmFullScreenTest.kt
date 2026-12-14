package com.offline.reminder

import android.app.NotificationManager
import android.os.Build
import android.view.WindowManager
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AlarmFullScreenTest {
    @Test
    fun fullScreenAlarmPermissionAndWindowFlagsAreAvailable() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        if (Build.VERSION.SDK_INT >= 34) {
            val manager = context.getSystemService(NotificationManager::class.java)
            assertTrue("Full-screen intent permission is not available", manager.canUseFullScreenIntent())
        }

        ActivityScenario.launch(AlarmActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val flags = activity.window.attributes.flags
                assertTrue("Alarm activity is not lock-screen visible", flags and WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED != 0)
                assertTrue("Alarm activity does not turn screen on", flags and WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON != 0)
            }
        }
    }
}
