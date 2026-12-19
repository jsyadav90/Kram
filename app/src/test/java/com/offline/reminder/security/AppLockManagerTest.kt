package com.offline.reminder.security

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppLockManagerTest {
    @Test
    fun pinValidationRequiresSixToTwelveDigits() {
        assertFalse(AppLockManager.isValidPin("12345".toCharArray()))
        assertTrue(AppLockManager.isValidPin("123456".toCharArray()))
        assertTrue(AppLockManager.isValidPin("123456789012".toCharArray()))
        assertFalse(AppLockManager.isValidPin("12345a".toCharArray()))
        assertFalse(AppLockManager.isValidPin("1234567890123".toCharArray()))
    }

    @Test
    fun patternValidationRequiresFourToNineUniqueGridDots() {
        assertFalse(AppLockManager.isValidPattern(intArrayOf(0, 1, 2)))
        assertTrue(AppLockManager.isValidPattern(intArrayOf(0, 1, 2, 4)))
        assertTrue(AppLockManager.isValidPattern(intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8)))
        assertFalse(AppLockManager.isValidPattern(intArrayOf(0, 1, 1, 2)))
        assertFalse(AppLockManager.isValidPattern(intArrayOf(0, 1, 2, 3, 9)))
    }
}
