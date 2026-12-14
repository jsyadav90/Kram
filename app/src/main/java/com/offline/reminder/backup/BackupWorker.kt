package com.offline.reminder.backup

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.offline.reminder.data.ReminderDatabase
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.room.withTransaction
import com.google.android.gms.tasks.Task

class BackupWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result {
        val automatic = inputData.getBoolean(INPUT_AUTOMATIC, false)
        if (automatic && !BackupStateStore.automaticEnabled(applicationContext)) return Result.success()
        if (BackupStateStore.accountEmail(applicationContext).isNullOrBlank()) {
            BackupStateStore.setStatus(applicationContext, "AUTH_REQUIRED", "Connect a Google account in Backup & Restore.")
            return Result.failure()
        }
        val selectedAccount = BackupStateStore.accountEmail(applicationContext)!!
        val vaultAccount = BackupStateStore.vaultAccountEmail(applicationContext)
        val pendingVaultAccount = BackupStateStore.pendingVaultAccountEmail(applicationContext)
        if (vaultAccount != null && !vaultAccount.equals(selectedAccount, ignoreCase = true) &&
            !pendingVaultAccount.equals(selectedAccount, ignoreCase = true)) {
            BackupStateStore.setStatus(
                applicationContext,
                "ACCOUNT_MISMATCH",
                "This encrypted backup vault belongs to $vaultAccount. Set up a new vault before backing up to another account."
            )
            return Result.failure()
        }
        val manifest = try {
            BackupStateStore.keyManifest(applicationContext)
        } catch (failure: Exception) {
            BackupStateStore.setStatus(applicationContext, "FAILED", failure.message ?: "Saved backup key settings are invalid.")
            return Result.failure()
        }
        if (manifest == null) {
            BackupStateStore.setStatus(applicationContext, "SETUP_REQUIRED", "Set a backup passphrase and recovery code before backing up.")
            return Result.failure()
        }
        val masterKey = try {
            BackupCrypto.loadLocalMasterKey(applicationContext)
        } catch (failure: Exception) {
            BackupStateStore.setStatus(applicationContext, "FAILED", failure.message ?: "Could not unlock the local backup key.")
            return Result.failure()
        }
        if (masterKey == null) {
            BackupStateStore.setStatus(applicationContext, "SETUP_REQUIRED", "Set up encrypted Backup & Restore on this device first.")
            return Result.failure()
        }

        BackupStateStore.markAttempt(applicationContext)
        return try {
            setProgress(workDataOf(PROGRESS_STAGE to "Authorizing Google Drive"))
            val authorization = authorizeSilently()
            if (authorization.hasResolution()) {
                BackupStateStore.setStatus(
                    applicationContext,
                    "AUTH_REQUIRED",
                    "Google requires you to reconnect the backup account. Open Backup & Restore to continue."
                )
                return Result.failure()
            }
            val token = authorization.accessToken
                ?: throw IOException("Google did not provide an access token.")
            val client = GoogleDriveBackupClient(token)
            val accountEmail = client.getAccountEmail()
            if (!accountEmail.equals(BackupStateStore.accountEmail(applicationContext), ignoreCase = true)) {
                BackupStateStore.setStatus(
                    applicationContext,
                    "AUTH_REQUIRED",
                    "The authorized Google account does not match the account selected for Kram backups."
                )
                return Result.failure()
            }

            setProgress(workDataOf(PROGRESS_STAGE to "Preparing encrypted backup"))
            val files = client.listAppDataFiles()
            val manifestNamePrefix = "kram-key-${manifest.keyId}-"
            val latestManifest = files
                .filter { it.name.startsWith(manifestNamePrefix) }
                .maxOfOrNull { it.name.removePrefix(manifestNamePrefix).removeSuffix(".json").toLongOrNull() ?: 0L }
                ?: 0L
            if (latestManifest < manifest.updatedAt) {
                client.upload(
                    "$manifestNamePrefix${manifest.updatedAt}.json",
                    "application/json",
                    BackupCrypto.encodeManifest(manifest).toByteArray(Charsets.UTF_8)
                )
            }
            BackupStateStore.markManifestUploaded(applicationContext, accountEmail)

            val database = ReminderDatabase.get(applicationContext)
            val reminders = database.withTransaction { database.reminderDao().getAllSnapshot() }
            val preferences = BackupPreferences.snapshot(applicationContext)
            val archive = BackupCrypto.encryptArchive(
                masterKey = masterKey,
                reminders = reminders,
                preferences = preferences,
                appVersion = applicationContext.packageManager
                    .getPackageInfo(applicationContext.packageName, 0).versionName ?: "unknown",
                keyId = manifest.keyId
            )
            val archiveBytes = BackupCrypto.encodeArchive(archive).toByteArray(Charsets.UTF_8)
            try {
                setProgress(workDataOf(PROGRESS_STAGE to "Uploading encrypted backup"))
                val uploaded = client.upload(
                    "kram-backup-${archive.createdAt}-${archive.backupId}.json",
                    "application/json",
                    archiveBytes
                )
                BackupStateStore.markSuccess(applicationContext, uploaded.id, uploaded.sizeBytes)
                setProgress(workDataOf(PROGRESS_STAGE to "Backup successful"))
                Result.success()
            } finally {
                archiveBytes.fill(0)
            }
        } catch (failure: IOException) {
            if (failure.message?.contains("authorization expired", ignoreCase = true) == true) {
                BackupStateStore.setStatus(applicationContext, "AUTH_REQUIRED", failure.message)
                return Result.failure()
            }
            BackupStateStore.setStatus(applicationContext, "FAILED", failure.message ?: "The backup upload failed.")
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        } catch (failure: Exception) {
            BackupStateStore.setStatus(applicationContext, "FAILED", failure.message ?: "The backup could not be completed.")
            Result.failure()
        } finally {
            masterKey.fill(0)
        }
    }

    private suspend fun authorizeSilently() = withContext(Dispatchers.IO) {
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(
                listOf(
                    Scope(GoogleDriveAuthorization.DRIVE_SCOPE),
                    Scope(GoogleDriveAuthorization.EMAIL_SCOPE),
                    Scope("openid")
                )
            )
            .build()
        Identity.getAuthorizationClient(applicationContext).authorize(request).awaitTask()
    }

    private suspend fun <T> Task<T>.awaitTask(): T =
        suspendCancellableCoroutine { continuation ->
            addOnSuccessListener { value ->
                if (continuation.isActive) continuation.resume(value)
            }
            addOnFailureListener { failure ->
                if (continuation.isActive) continuation.resumeWithException(failure)
            }
            addOnCanceledListener {
                if (continuation.isActive) continuation.cancel()
            }
        }

    companion object {
        const val INPUT_AUTOMATIC = "automatic"
        const val PROGRESS_STAGE = "stage"
        private const val MAX_RETRIES = 5
    }
}
