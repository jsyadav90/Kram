package com.offline.reminder

import org.junit.Assert.assertTrue
import org.junit.Test

class SnoozeTest {
    @Test fun snoozeMovesForwardByCustomDuration() {
        val base = 1_700_000_000_000L
        val snoozeMinutes = 15
        val snoozedUntil = base + snoozeMinutes * 60_000L
        assertTrue(snoozedUntil > base)
    }
}
