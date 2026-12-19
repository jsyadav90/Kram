package com.offline.reminder.backup

import android.content.Context
import android.content.SharedPreferences

object BackupPreferences {
    private val allowedKeys = setOf(
        "dark",
        "24h",
        "date_pattern",
        "start_of_week",
        "default_alarm_type",
        "alarm_volume",
        "notification_behavior",
        "snooze_unit",
        "snooze",
        "snooze_limit",
        "default_sound",
        "vibration",
        "default_ringtone_uri",
        "notifications_enabled",
        "notification_sound",
        "notification_vibration",
        "alarm_ring_minutes",
        "cleanup_value",
        "cleanup_unit"
    )
    private val ignoredLegacyKeys = setOf("font_scale")

    fun containsBackupPreference(key: String?): Boolean = key != null && key in allowedKeys

    fun snapshot(context: Context): List<BackupPreference> {
        val values = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).all
        return values.entries
            .filter { it.key in allowedKeys }
            .map { (key, value) ->
                when (value) {
                    is Boolean -> BackupPreference(key, "BOOLEAN", value.toString())
                    is Int -> BackupPreference(key, "INT", value.toString())
                    is Long -> BackupPreference(key, "LONG", value.toString())
                    is Float -> BackupPreference(key, "FLOAT", value.toString())
                    is String -> BackupPreference(key, "STRING", value)
                    else -> throw IllegalStateException("Unsupported setting type for '$key'.")
                }
            }
    }

    fun restore(context: Context, values: List<BackupPreference>) {
        require(values.map { it.key }.distinct().size == values.size) {
            "The backup contains duplicate setting entries."
        }
        val editor = context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE).edit()
        (allowedKeys + ignoredLegacyKeys).forEach(editor::remove)
        values.forEach { preference ->
            require(preference.key in allowedKeys || preference.key in ignoredLegacyKeys) {
                "The backup contains an unsupported setting."
            }
            if (preference.key in ignoredLegacyKeys) return@forEach
            when (preference.type) {
                "BOOLEAN" -> editor.putBoolean(preference.key, preference.value.toBooleanStrict())
                "INT" -> editor.putInt(preference.key, preference.value.toInt())
                "LONG" -> editor.putLong(preference.key, preference.value.toLong())
                "FLOAT" -> editor.putFloat(preference.key, preference.value.toFloat())
                "STRING" -> editor.putString(preference.key, preference.value)
                else -> throw IllegalArgumentException("The backup contains an invalid setting type.")
            }
        }
        check(editor.commit()) { "Could not restore application preferences." }
    }
}
