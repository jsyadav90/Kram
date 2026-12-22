package com.offline.reminder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.ZonedDateTime

class ManualTimeTest {
    @Test fun twelveHourTimeParsesAmAndPm() {
        assertEquals(23 to 45, parseManualTime("11:45 PM", false))
        assertEquals(0 to 5, parseManualTime("12:05 AM", false))
    }

    @Test fun twentyFourHourTimeParses() {
        assertEquals(23 to 45, parseManualTime("23:45", true))
        assertEquals(0 to 5, parseManualTime("00:05", true))
    }

    @Test fun invalidManualTimeIsRejected() {
        assertNull(parseManualTime("25:00", true))
        assertNull(parseManualTime("13:00 PM", false))
        assertNull(parseManualTime("not a time", false))
    }

    @Test fun pastScheduleIsRejected() {
        assertEquals(false, isFutureSchedule(1_000L, 1_001L))
        assertEquals(false, isFutureSchedule(1_000L, 1_000L))
        assertEquals(true, isFutureSchedule(1_001L, 1_000L))
    }

    @Test fun minuteDialLabelsAreEvenlySpacedAroundTheClock() {
        assertEquals(0f, clockDialLabelAngle("MINUTE", 0, false))
        assertEquals(30f, clockDialLabelAngle("MINUTE", 1, false))
        assertEquals(330f, clockDialLabelAngle("MINUTE", 11, false))
    }

    @Test fun clockDialSelectionSnapsTo24HourAndSingleMinuteSteps() {
        assertEquals(2, clockDialSelection("HOUR", 30f, true))
        assertEquals(23, clockDialSelection("HOUR", 345f, true))
        assertEquals(4, clockDialSelection("MINUTE", 24f, true))
        assertEquals(59, clockDialSelection("MINUTE", 354f, true))
    }

    @Test fun twentyFourHourDialUsesSeparateOuterAndInnerRings() {
        assertEquals(0, clockDialHourForRing(0f, innerRing = false))
        assertEquals(11, clockDialHourForRing(330f, innerRing = false))
        assertEquals(12, clockDialHourForRing(0f, innerRing = true))
        assertEquals(23, clockDialHourForRing(330f, innerRing = true))
    }

    @Test fun pmHoursDisplayAsOneThroughElevenOnTheDial() {
        assertEquals(0, clockDialDisplayHour(0))
        assertEquals(12, clockDialDisplayHour(12))
        assertEquals(1, clockDialDisplayHour(13))
        assertEquals(2, clockDialDisplayHour(14))
        assertEquals(11, clockDialDisplayHour(23))
    }

    @Test fun clockHandAnimatesAcrossZeroByTheShortestDirection() {
        assertEquals(360f, shortestClockHandTarget(350f, 0f))
        assertEquals(-10f, shortestClockHandTarget(10f, 350f))
    }

    @Test fun selectedTimeDropsSecondsAndNanoseconds() {
        val initial = ZonedDateTime.parse("2026-12-11T17:49:37.123456789+05:30[Asia/Kolkata]")
        val selected = setManualTimeAtMinutePrecision(initial, 17, 56)
        assertEquals(17, selected.hour)
        assertEquals(56, selected.minute)
        assertEquals(0, selected.second)
        assertEquals(0, selected.nano)
    }
}
