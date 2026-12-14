package com.offline.reminder.backup

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

object BackupStateStore {
    private const val PREFERENCES = "backup_state"
    private const val AUTO_ENABLED = "automatic_backup_enabled"
    private const val FREQUENCY = "backup_frequency"
    private const val NETWORK_POLICY = "backup_network_policy"
    private const val ACCOUNT_EMAIL = "account_email"
    private const val VAULT_ACCOUNT_EMAIL = "vault_account_email"
    private const val PENDING_VAULT_ACCOUNT_EMAIL = "pending_vault_account_email"
    private const val KEY_MANIFEST = "key_manifest"
    private const val MANIFEST_UPLOADED = "key_manifest_uploaded"
    private const val STATUS = "backup_status"
    private const val LAST_ATTEMPT = "last_attempt_at"
    private const val LAST_SUCCESS = "last_success_at"
    private const val LAST_ERROR = "last_error"
    private const val LAST_SIZE = "last_backup_size"
    private const val LAST_BACKUP_ID = "last_backup_id"
    private const val PASSPHRASE_REMINDER_ENABLED = "passphrase_reminder_enabled"

    fun automaticEnabled(context: Context): Boolean = prefs(context).getBoolean(AUTO_ENABLED, false)
    fun frequency(context: Context): String = prefs(context).getString(FREQUENCY, "WEEKLY") ?: "WEEKLY"
    fun networkPolicy(context: Context): String = prefs(context).getString(NETWORK_POLICY, "ANY") ?: "ANY"
    fun accountEmail(context: Context): String? = prefs(context).getString(ACCOUNT_EMAIL, null)
    fun vaultAccountEmail(context: Context): String? = prefs(context).getString(VAULT_ACCOUNT_EMAIL, null)
    fun pendingVaultAccountEmail(context: Context): String? =
        prefs(context).getString(PENDING_VAULT_ACCOUNT_EMAIL, null)
    fun keyManifest(context: Context): BackupKeyManifest? =
        prefs(context).getString(KEY_MANIFEST, null)?.let(BackupCrypto::decodeManifest)
    fun manifestUploaded(context: Context): Boolean = prefs(context).getBoolean(MANIFEST_UPLOADED, false)
    fun status(context: Context): String = prefs(context).getString(STATUS, "NEVER") ?: "NEVER"
    fun lastAttempt(context: Context): Long = prefs(context).getLong(LAST_ATTEMPT, 0L)
    fun lastSuccess(context: Context): Long = prefs(context).getLong(LAST_SUCCESS, 0L)
    fun lastError(context: Context): String? = prefs(context).getString(LAST_ERROR, null)
    fun lastSize(context: Context): Long = prefs(context).getLong(LAST_SIZE, 0L)
    fun lastBackupId(context: Context): String? = prefs(context).getString(LAST_BACKUP_ID, null)
    fun passphraseReminderEnabled(context: Context): Boolean =
        prefs(context).getBoolean(PASSPHRASE_REMINDER_ENABLED, true)

    fun setAutomaticEnabled(context: Context, enabled: Boolean) {
        save(context, prefs(context).edit().putBoolean(AUTO_ENABLED, enabled))
        BackupScheduler.refresh(context)
    }

    fun setFrequency(context: Context, frequency: String) {
        require(frequency in setOf("ON_CHANGE", "DAILY", "WEEKLY", "MONTHLY"))
        save(context, prefs(context).edit().putString(FREQUENCY, frequency))
        BackupScheduler.refresh(context)
    }

    fun setNetworkPolicy(context: Context, networkPolicy: String) {
        require(networkPolicy in setOf("ANY", "WIFI_ONLY"))
        save(context, prefs(context).edit().putString(NETWORK_POLICY, networkPolicy))
        BackupScheduler.refresh(context)
    }

    fun saveAccount(context: Context, email: String) {
        require(email.isNotBlank())
        save(context, prefs(context).edit().putString(ACCOUNT_EMAIL, email))
    }

    fun disconnectAccount(context: Context) {
        save(context, prefs(context).edit().remove(ACCOUNT_EMAIL).putBoolean(AUTO_ENABLED, false))
        BackupScheduler.refresh(context)
        setStatus(context, "AUTH_REQUIRED", "Reconnect a Google account to create or restore cloud backups.")
    }

    fun saveManifest(context: Context, manifest: BackupKeyManifest) {
        save(
            context,
            prefs(context).edit()
                .putString(KEY_MANIFEST, BackupCrypto.encodeManifest(manifest))
                .putBoolean(MANIFEST_UPLOADED, false)
        )
        BackupPassphraseReminderScheduler.refresh(context)
    }

    fun setPassphraseReminderEnabled(context: Context, enabled: Boolean) {
        save(context, prefs(context).edit().putBoolean(PASSPHRASE_REMINDER_ENABLED, enabled))
        BackupPassphraseReminderScheduler.refresh(context)
    }

    fun clearManifest(context: Context) {
        save(context, prefs(context).edit().remove(KEY_MANIFEST).remove(MANIFEST_UPLOADED))
    }

    fun markManifestUploaded(context: Context, email: String) {
        save(
            context,
            prefs(context).edit()
                .putBoolean(MANIFEST_UPLOADED, true)
                .putString(VAULT_ACCOUNT_EMAIL, email)
                .remove(PENDING_VAULT_ACCOUNT_EMAIL)
        )
    }

    fun setPendingVaultAccount(context: Context, email: String) {
        require(email.isNotBlank())
        save(context, prefs(context).edit().putString(PENDING_VAULT_ACCOUNT_EMAIL, email))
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
                .putLong(LAST_ATTEMPT, System.currentTimeMillis())
                .putString(STATUS, "IN_PROGRESS")
                .remove(LAST_ERROR)
        )
    }

    fun markSuccess(context: Context, backupId: String, size: Long) {
        save(
            context,
            prefs(context).edit()
                .putLong(LAST_SUCCESS, System.currentTimeMillis())
                .putLong(LAST_SIZE, size)
                .putString(LAST_BACKUP_ID, backupId)
                .putString(STATUS, "SUCCESS")
                .remove(LAST_ERROR)
        )
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)

    private fun save(context: Context, editor: android.content.SharedPreferences.Editor) {
        check(editor.commit()) { "Could not save backup settings." }
    }
}

object BackupScheduler {
    private const val PERIODIC_NAME = "kram-automatic-backup"
    private const val CHANGE_NAME = "kram-change-backup"
    private const val MANUAL_NAME = "kram-manual-backup"

    fun refresh(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(PERIODIC_NAME)
        workManager.cancelUniqueWork(CHANGE_NAME)
        if (!BackupStateStore.automaticEnabled(context)) return

        val interval = when (BackupStateStore.frequency(context)) {
            "DAILY" -> 1L to TimeUnit.DAYS
            "MONTHLY" -> 30L to TimeUnit.DAYS
            else -> 7L to TimeUnit.DAYS
        }

        if (BackupStateStore.frequency(context) == "ON_CHANGE") return
        val request = PeriodicWorkRequestBuilder<BackupWorker>(interval.first, interval.second)
            .setConstraints(constraints(context, overrideNetworkPolicy = false))
            .setInputData(workDataOf(BackupWorker.INPUT_AUTOMATIC to true))
            .build()
        workManager.enqueueUniquePeriodicWork(PERIODIC_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    fun enqueueForChange(context: Context) {
        if (!BackupStateStore.automaticEnabled(context) || BackupStateStore.frequency(context) != "ON_CHANGE") return
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setInitialDelay(2, TimeUnit.MINUTES)
            .setConstraints(constraints(context, overrideNetworkPolicy = false))
            .setInputData(workDataOf(BackupWorker.INPUT_AUTOMATIC to true))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(CHANGE_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun enqueueManual(context: Context, overrideNetworkPolicy: Boolean = false) {
        val request = OneTimeWorkRequestBuilder<BackupWorker>()
            .setConstraints(constraints(context, overrideNetworkPolicy))
            .setInputData(workDataOf(BackupWorker.INPUT_AUTOMATIC to false))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(MANUAL_NAME, ExistingWorkPolicy.KEEP, request)
    }

    private fun constraints(context: Context, overrideNetworkPolicy: Boolean): Constraints {
        val requiresUnmetered = !overrideNetworkPolicy && BackupStateStore.networkPolicy(context) == "WIFI_ONLY"
        return Constraints.Builder()
            .setRequiredNetworkType(if (requiresUnmetered) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
    }
}

object BackupPassphraseReminderScheduler {
    private const val WORK_NAME = "kram-passphrase-reminder"

    fun refresh(context: Context) {
        val workManager = WorkManager.getInstance(context)
        workManager.cancelUniqueWork(WORK_NAME)
        if (!BackupStateStore.passphraseReminderEnabled(context) || !BackupCrypto.hasLocalMasterKey(context)) return

        val request = PeriodicWorkRequestBuilder<BackupPassphraseReminderWorker>(7, TimeUnit.DAYS).build()
        workManager.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.UPDATE, request)
    }
}
