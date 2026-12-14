package com.offline.reminder.backup

import android.content.Context
import androidx.room.withTransaction
import com.offline.reminder.ReminderScheduler
import com.offline.reminder.data.ReminderDatabase
import com.offline.reminder.data.ReminderEntity
import java.io.IOException

data class PreparedRestore(
    val archive: BackupArchive,
    val payload: BackupPayload,
    val manifest: BackupKeyManifest,
    val masterKey: ByteArray
)

data class RestoreResult(
    val restoredReminders: Int,
    val remindersNotScheduled: Int
)

object BackupRestoreRepository {
    suspend fun prepareRestore(
        client: GoogleDriveBackupClient,
        archiveFileId: String,
        passphrase: CharArray
    ): PreparedRestore {
        return try {
            val files = client.listAppDataFiles()
            val archiveText = client.download(archiveFileId).toString(Charsets.UTF_8)
            val archive = BackupCrypto.decodeArchive(archiveText)
            val manifestPrefix = "kram-key-${archive.keyId}-"
            val manifestFile = files
                .filter { it.name.startsWith(manifestPrefix) && it.name.endsWith(".json") }
                .maxByOrNull {
                    it.name.removePrefix(manifestPrefix).removeSuffix(".json").toLongOrNull() ?: 0L
                } ?: throw IOException("The encryption key record for this backup was not found.")
            val manifest = BackupCrypto.decodeManifest(client.download(manifestFile.id).toString(Charsets.UTF_8))
            require(manifest.keyId == archive.keyId) { "The backup key metadata does not match." }
            val masterKey = BackupCrypto.unlockWithPassphrase(manifest, passphrase)
            try {
                val payload = BackupCrypto.decryptArchive(archive, masterKey)
                PreparedRestore(archive, payload, manifest, masterKey)
            } catch (failure: Exception) {
                masterKey.fill(0)
                throw failure
            }
        } finally {
            passphrase.fill('\u0000')
        }
    }

    suspend fun applyRestore(
        context: Context,
        client: GoogleDriveBackupClient,
        prepared: PreparedRestore,
        newRecoveryCode: String,
        questionOneId: String,
        answerOne: CharArray,
        questionTwoId: String,
        answerTwo: CharArray
    ): RestoreResult {
        require(questionOneId != questionTwoId) { "Choose two different recovery questions." }
        val accountEmail = BackupStateStore.accountEmail(context)
            ?: throw IllegalStateException("Connect the Google account that owns this backup.")
        val database = ReminderDatabase.get(context)
        val previousReminders = database.withTransaction { database.reminderDao().getAllSnapshot() }
        val previousPreferences = BackupPreferences.snapshot(context)
        val updatedManifest = BackupCrypto.rewrapRecoveryCode(
            prepared.manifest,
            prepared.masterKey,
            newRecoveryCode
        )
        val manifestFile = client.upload(
            "kram-key-${updatedManifest.keyId}-${updatedManifest.updatedAt}.json",
            "application/json",
            BackupCrypto.encodeManifest(updatedManifest).toByteArray(Charsets.UTF_8)
        )
        require(manifestFile.id.isNotBlank()) { "Google Drive did not confirm the encryption key update." }

        try {
            BackupCrypto.saveLocalKey(context, prepared.masterKey, newRecoveryCode)
            BackupSecurityQuestions.saveAnswers(
                context,
                questionOneId,
                answerOne,
                questionTwoId,
                answerTwo
            )
            BackupStateStore.saveManifest(context, updatedManifest)
            BackupStateStore.markManifestUploaded(context, accountEmail)
            database.withTransaction {
                database.reminderDao().replaceAll(prepared.payload.reminders)
            }
            try {
                BackupPreferences.restore(context, prepared.payload.preferences)
            } catch (failure: Exception) {
                database.withTransaction {
                    database.reminderDao().replaceAll(previousReminders)
                }
                BackupPreferences.restore(context, previousPreferences)
                throw failure
            }
        } catch (failure: Exception) {
            answerOne.fill('\u0000')
            answerTwo.fill('\u0000')
            throw failure
        }
        answerOne.fill('\u0000')
        answerTwo.fill('\u0000')

        val idsToCancel = (previousReminders.map { it.id } + prepared.payload.reminders.map { it.id }).distinct()
        idsToCancel.forEach { reminderId ->
            ReminderScheduler.cancel(context, reminderId)
            com.offline.reminder.AlarmPlaybackService.stop(context, reminderId)
            val notifications = context.getSystemService(android.app.NotificationManager::class.java)
            notifications.cancel(reminderId.toInt())
            notifications.cancel(reminderId.toInt() + 600000)
        }
        context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            .edit()
            .putStringSet(com.offline.reminder.AppPreferencesState.RINGING_REMINDER_IDS_KEY, emptySet())
            .apply()
        com.offline.reminder.AppPreferencesState.refreshRingingReminders(context)
        val now = System.currentTimeMillis()
        var unscheduled = 0
        prepared.payload.reminders.forEach { reminder ->
            if (isFutureReminder(reminder, now) && !ReminderScheduler.schedule(context, reminder)) unscheduled++
        }
        BackupStateStore.setStatus(context, "RESTORE_SUCCESS")
        return RestoreResult(prepared.payload.reminders.size, unscheduled)
    }

    private fun isFutureReminder(reminder: ReminderEntity, now: Long): Boolean =
        reminder.active && !reminder.completed &&
            (reminder.snoozedUntil ?: reminder.scheduledAt) > now
}
