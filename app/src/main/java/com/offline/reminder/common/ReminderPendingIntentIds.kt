package com.offline.reminder.common

object ReminderPendingIntentIds {
    fun alarmRequestCode(reminderId: Long): Int =
        mix(reminderId, 0x4D545243L).toInt() and Int.MAX_VALUE

    fun alarmActivityRequestCode(reminderId: Long): Int =
        mix(reminderId, 0x4D544143L).toInt() and Int.MAX_VALUE

    private fun mix(reminderId: Long, salt: Long): Long {
        var value = reminderId xor salt
        value = (value xor (value ushr 30)) * -4658895280553007687L
        value = (value xor (value ushr 27)) * -7723592293110705685L
        return value xor (value ushr 31)
    }

    fun legacyRequestCode(reminderId: Long): Int =
        reminderId.toInt()

    fun legacyAlarmActivityRequestCode(reminderId: Long): Int =
        reminderId.toInt() + 700000
}
