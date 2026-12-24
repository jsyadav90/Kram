package com.offline.reminder

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundAlarmRoutingTest {
    @Test
    fun loudAlarmsKeepTheirExistingForegroundServiceRoute() {
        assertTrue(
            shouldUseForegroundAlarm(
                alarmType = "LOUD_ALARM",
                reminderNotificationsEnabled = false,
                notificationsEnabled = false,
                soundEnabled = false,
                vibrationEnabled = false
            )
        )
    }

    @Test
    fun notificationRemindersUseForegroundServiceOnlyForEnabledAlerts() {
        assertTrue(
            shouldUseForegroundAlarm(
                alarmType = "NOTIFICATION",
                reminderNotificationsEnabled = true,
                notificationsEnabled = true,
                soundEnabled = false,
                vibrationEnabled = true
            )
        )
        assertFalse(
            shouldUseForegroundAlarm(
                alarmType = "NOTIFICATION",
                reminderNotificationsEnabled = true,
                notificationsEnabled = true,
                soundEnabled = false,
                vibrationEnabled = false
            )
        )
        assertFalse(
            shouldUseForegroundAlarm(
                alarmType = "NOTIFICATION",
                reminderNotificationsEnabled = true,
                notificationsEnabled = false,
                soundEnabled = true,
                vibrationEnabled = true
            )
        )
    }
}
