package com.offline.reminder.backup

import android.content.Context
import android.net.Uri
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

object BackupStateStore {
    private const val PREFERENCES = "backup_state"
    private const val BACKUP_ENABLED = "backup_enabled"
    private const val AUTO_ENABLED = "automatic_backup_enabled"
    private const val FREQUENCY = "backup_frequency"
    private const val SCHEDULE_HOUR = "backup_schedule_hour"
    private const val SCHEDULE_MINUTE = "backup_schedule_minute"
    private const val WEEKLY_DAY = "backup_weekly_day"
    private const val MONTHLY_DATE = "backup_monthly_date"
    private const val FOLDER_URI = "local_backup_folder_uri"
    private const val KEY_MANIFEST = "key_manifest"
    private const val STATUS = "backup_status"
    private const val LAST_SUCCESS = "last_success_at"
    private const val LAST_ERROR = "last_error"
    private const val PASSPHRASE_REMINDER_ENABLED = "passphrase_reminder_enabled"

    fun backupEnabled(context: Context): Boolean =
        prefs(context).getBoolean(BACKUP_ENABLED, automaticEnabled(context))
    fun automaticEnabled(context: Context): Boolean = prefs(context).getBoolean(AUTO_ENABLED, false)
    fun frequency(context: Context): String =
        when (prefs(context).getString(FREQUENCY, "IMMEDIATELY")) {
            "ON_CHANGE" -> "IMMEDIATELY"
            "DAILY", "WEEKLY", "MONTHLY" -> prefs(context).getString(FREQUENCY, "IMMEDIATELY")!!
            else -> "IMMEDIATELY"
        }
    fun scheduleHour(context: Context): Int = prefs(context).getInt(SCHEDULE_HOUR, 9)
    fun scheduleMinute(context: Context): Int = prefs(context).getInt(SCHEDULE_MINUTE, 0)
    fun weeklyDay(context: Context): Int = prefs(context).getInt(WEEKLY_DAY, 1)
    fun monthlyDate(context: Context): Int = prefs(context).getInt(MONTHLY_DATE, 1)
    fun backupReady(context: Context): Boolean {
        val folder = folderUri(context) ?: return false
        val folderAccessAvailable = context.contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == folder && permission.isReadPermission && permission.isWritePermission
        }
        val manifest = keyManifest(context) ?: return false
        return folderAccessAvailable &&
            BackupCrypto.hasLocalMasterKey(context) &&
            BackupCrypto.hasRecoveryQuestions(manifest)
    }
    fun folderUri(context: Context): Uri? =
        prefs(context).getString(FOLDER_URI, null)?.let(Uri::parse)
    fun keyManifest(context: Context): BackupKeyManifest? =
        prefs(context).getString(KEY_MANIFEST, null)?.let(BackupCrypto::decodeManifest)
    fun status(context: Context): String = prefs(context).getString(STATUS, "NEVER") ?: "NEVER"
    fun lastSuccess(context: Context): Long = prefs(context).getLong(LAST_SUCCESS, 0L)
    fun lastError(context: Context): String? = prefs(context).getString(LAST_ERROR, null)
    fun passphraseReminderEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PASSPHRASE_REMINDER_ENABLED, true)

    fun saveFolderUri(context: Context, uri: Uri) {
        save(context, prefs(context).edit().putString(FOLDER_URI, uri.toString()))
        BackupScheduler.refresh(context)
        BackupScheduler.enqueueAutomaticNow(context)
    }

    fun saveManifest(context: Context, manifest: BackupKeyManifest) {
        save(context, prefs(context).edit().putString(KEY_MANIFEST, BackupCrypto.encodeManifest(manifest)))
        BackupPassphraseReminderScheduler.refresh(context)
        BackupScheduler.refresh(context)
        BackupScheduler.enqueueAutomaticNow(context)
    }

    fun restoreManifest(context: Context, manifest: BackupKeyManifest?) {
        val editor = prefs(context).edit()
        if (manifest == null) editor.remove(KEY_MANIFEST)
        else editor.putString(KEY_MANIFEST, BackupCrypto.encodeManifest(manifest))
        save(context, editor)
        BackupPassphraseReminderScheduler.refresh(context)
    }

    fun clearBackupSecurity(context: Context) {
        BackupCrypto.removeLocalMasterKey(context)
        restoreManifest(context, null)
    }

    fun setAutomaticEnabled(context: Context, enabled: Boolean) {
        save(context, prefs(context).edit().putBoolean(AUTO_ENABLED, enabled))
        BackupScheduler.refresh(context)
    }

    fun setBackupEnabled(context: Context, enabled: Boolean) {
        check(!enabled || backupReady(context)) {
            "Choose a backup folder and configure a passkey and recovery questions before enabling Local backup."
        }
        save(context, prefs(context).edit().putBoolean(BACKUP_ENABLED, enabled))
        setAutomaticEnabled(context, enabled)
        if (enabled) BackupScheduler.enqueueAutomaticNow(context)
    }

    fun setFrequency(context: Context, frequency: String) {
        require(frequency in setOf("IMMEDIATELY", "DAILY", "WEEKLY", "MONTHLY"))
        save(context, prefs(context).edit().putString(FREQUENCY, frequency))
        BackupScheduler.refresh(context)
        if (frequency == "IMMEDIATELY") BackupScheduler.enqueueAutomaticNow(context)
    }

    fun setScheduleTime(context: Context, hour: Int, minute: Int) {
        require(hour in 0..23 && minute in 0..59)
        save(context, prefs(context).edit().putInt(SCHEDULE_HOUR, hour).putInt(SCHEDULE_MINUTE, minute))
        BackupScheduler.refresh(context)
    }

    fun setWeeklyDay(context: Context, day: Int) {
        require(day in 1..7)
        save(context, prefs(context).edit().putInt(WEEKLY_DAY, day))
        BackupScheduler.refresh(context)
    }

    fun setMonthlyDate(context: Context, date: Int) {
        require(date in 1..31)
        save(context, prefs(context).edit().putInt(MONTHLY_DATE, date))
        BackupScheduler.refresh(context)
    }

    fun setStatus(context: Context, status: String, error: String? = null) {
        val editor = prefs(context).edit().putString(STATUS, status)
        if (error == null) editor.remove(LAST_ERROR) else editor.putString(LAST_ERROR, error)
        save(context, editor)
    }

    fun markAttempt(context: Context) {
        save(
            context,
            prefs(context).edit()
                .putString(STATUS, "IN_PROGRESS")
                .remove(LAST_ERROR)
        )
    }

    fun markSuccess(context: Context) {
        save(
            context,
            prefs(context).edit()
                .putLong(LAST_SUCCESS, System.currentTimeMillis())
                .putString(STATUS, "SUCCESS")
                .remove(LAST_ERROR)
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private fun save(context: Context, editor: android.content.SharedPreferences.Editor) {
        check(editor.commit()) { "Could not save backup settings." }
    }
}

internal fun nextScheduledTime(
    now: ZonedDateTime,
    frequency: String,
    hour: Int,
    minute: Int,
    weeklyDay: Int,
    monthlyDate: Int
): ZonedDateTime {
    require(hour in 0..23 && minute in 0..59)
    require(weeklyDay in 1..7 && monthlyDate in 1..31)
    val time = LocalTime.of(hour, minute)
    val today = now.toLocalDate()
    return when (frequency) {
        "DAILY" -> {
            val candidate = today.atTime(time).atZone(now.zone)
            if (candidate.isAfter(now)) candidate else candidate.plusDays(1)
        }
        "WEEKLY" -> {
            val daysUntil = (weeklyDay - now.dayOfWeek.value + 7) % 7
            val candidate = today.plusDays(daysUntil.toLong()).atTime(time).atZone(now.zone)
            if (candidate.isAfter(now)) candidate else candidate.plusDays(7)
        }
        "MONTHLY" -> {
            val month = YearMonth.from(today)
            val candidate = month.atDay(monthlyDate.coerceAtMost(month.lengthOfMonth()))
                .atTime(time).atZone(now.zone)
            if (candidate.isAfter(now)) candidate else {
                val nextMonth = month.plusMonths(1)
                nextMonth.atDay(monthlyDate.coerceAtMost(nextMonth.lengthOfMonth()))
                    .atTime(time).atZone(now.zone)
            }
        }
        else -> throw IllegalArgumentException("Unsupported backup frequency.")
    }
}

object BackupScheduler {
    private const val SCHEDULED_NAME = "MyTick-scheduled-backup"
    private const val CHANGE_NAME = "MyTick-change-backup"
    private const val MANUAL_NAME = "MyTick-manual-backup"

    fun refresh(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(SCHEDULED_NAME)
        workManager.cancelUniqueWork(CHANGE_NAME)
        if (BackupStateStore.backupEnabled(context) &&
            BackupStateStore.automaticEnabled(context) &&
            BackupStateStore.backupReady(context) &&
            BackupStateStore.frequency(context) != "IMMEDIATELY"
        ) {
            enqueueNextScheduled(context)
        }
    }

    fun enqueueForChange(context: Context) {
        if (!BackupStateStore.backupEnabled(context) ||
            !BackupStateStore.automaticEnabled(context) ||
            !BackupStateStore.backupReady(context) ||
            BackupStateStore.frequency(context) != "IMMEDIATELY"
        ) return
        enqueueAutomaticNow(context)
    }

    fun enqueueAutomaticNow(context: Context) {
        if (!BackupStateStore.backupEnabled(context) ||
            !BackupStateStore.automaticEnabled(context) ||
            !BackupStateStore.backupReady(context)
        ) return
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInputData(androidx.work.workDataOf(BackupWorker.INPUT_AUTOMATIC to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(CHANGE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun enqueueNextScheduled(context: Context) {
        if (!BackupStateStore.backupEnabled(context) ||
            !BackupStateStore.automaticEnabled(context) ||
            !BackupStateStore.backupReady(context)
        ) return
        val frequency = BackupStateStore.frequency(context)
        if (frequency == "IMMEDIATELY") return

        val zone = ZoneId.systemDefault()
        val now = ZonedDateTime.now(zone)
        val next = nextScheduledTime(
            now,
            frequency,
            BackupStateStore.scheduleHour(context),
            BackupStateStore.scheduleMinute(context),
            BackupStateStore.weeklyDay(context),
            BackupStateStore.monthlyDate(context)
        )
        val delay = Duration.between(now, next).toMillis().coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .setInputData(androidx.work.workDataOf(BackupWorker.INPUT_AUTOMATIC to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            SCHEDULED_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request
        )
    }

    fun enqueueManual(context: Context) {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInputData(androidx.work.workDataOf(BackupWorker.INPUT_AUTOMATIC to false))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(MANUAL_NAME, ExistingWorkPolicy.REPLACE, request)
    }
}

object BackupPassphraseReminderScheduler {
    private const val WORK_NAME = "MyTick-passphrase-reminder"

    fun refresh(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(WORK_NAME)
        if (!BackupStateStore.passphraseReminderEnabled(context) || !BackupCrypto.hasLocalMasterKey(context)) return

        val request = PeriodicWorkRequestBuilder<BackupPassphraseReminderWorker>(7, TimeUnit.DAYS).build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
