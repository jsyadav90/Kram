package com.offline.reminder.backup

import android.content.Context
import androidx.room.withTransaction
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.offline.reminder.data.ReminderDatabase
import java.io.IOException

class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val automatic = inputData.getBoolean(INPUT_AUTOMATIC, false)
        if (automatic && (!BackupStateStore.backupEnabled(applicationContext) ||
                !BackupStateStore.automaticEnabled(applicationContext))
        ) return Result.success()

        val treeUri = BackupStateStore.folderUri(applicationContext)
            ?: return fail("Choose a local folder for MyTick backups.")
        val manifest = try {
            BackupStateStore.keyManifest(applicationContext)
        } catch (failure: Exception) {
            return fail(failure.message ?: "Saved backup key settings are invalid.")
        } ?: return fail("Set up an encrypted backup passkey before backing up.")
        val masterKey = try {
            BackupCrypto.loadLocalMasterKey(applicationContext)
        } catch (failure: Exception) {
            return fail(failure.message ?: "Could not unlock the local backup key.")
        } ?: return fail("Set up encrypted backups on this device first.")

        BackupStateStore.markAttempt(applicationContext)
        return try {
            val database = ReminderDatabase.get(applicationContext)
            val reminders = database.withTransaction { database.reminderDao().getAllSnapshot() }
            val archive = BackupCrypto.encryptArchive(
                masterKey = masterKey,
                reminders = reminders,
                preferences = BackupPreferences.snapshot(applicationContext),
                appVersion = applicationContext.packageManager
                    .getPackageInfo(applicationContext.packageName, 0).versionName ?: "unknown",
                keyId = manifest.keyId
            )
            val size = LocalBackupStorage.write(
                context = applicationContext,
                treeUri = treeUri,
                manifest = manifest,
                archive = archive,
                masterKey = masterKey
            )
            BackupStateStore.markSuccess(applicationContext, size)
            if (automatic) BackupScheduler.enqueueNextScheduled(applicationContext)
            Result.success()
        } catch (failure: IOException) {
            BackupStateStore.setStatus(applicationContext, "FAILED", failure.message ?: "The local backup failed.")
            if (runAttemptCount < MAX_RETRIES) Result.retry()
            else {
                if (automatic) BackupScheduler.enqueueNextScheduled(applicationContext)
                Result.failure()
            }
        } catch (failure: Exception) {
            BackupStateStore.setStatus(applicationContext, "FAILED", failure.message ?: "The local backup failed.")
            if (automatic) BackupScheduler.enqueueNextScheduled(applicationContext)
            Result.failure()
        } finally {
            masterKey.fill(0)
        }
    }

    private fun fail(message: String): Result {
        BackupStateStore.setStatus(applicationContext, "SETUP_REQUIRED", message)
        return Result.failure()
    }

    companion object {
        const val INPUT_AUTOMATIC = "automatic"
        private const val MAX_RETRIES = 5
    }
}
