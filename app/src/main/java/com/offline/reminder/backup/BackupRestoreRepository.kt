package com.offline.reminder.backup

import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.offline.reminder.AlarmPlaybackService
import com.offline.reminder.AppPreferencesState
import com.offline.reminder.ReminderScheduler
import com.offline.reminder.data.ReminderDatabase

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
        context: Context,
        fileUri: Uri,
        passphrase: CharArray
    ): PreparedRestore {
        return try {
            val envelope = LocalBackupStorage.read(context, fileUri)
            val masterKey = BackupCrypto.unlockWithPassphrase(envelope.manifest, passphrase)
            prepareWithMasterKey(envelope, masterKey)
        } finally {
            passphrase.fill('\u0000')
        }
    }

    suspend fun prepareRestoreWithAnswers(
        context: Context,
        fileUri: Uri,
        answers: Map<Int, CharArray>
    ): PreparedRestore {
        return try {
            val envelope = LocalBackupStorage.read(context, fileUri)
            val masterKey = BackupCrypto.unlockWithRecoveryAnswers(envelope.manifest, answers)
            prepareWithMasterKey(envelope, masterKey)
        } finally {
            answers.values.forEach { it.fill('\u0000') }
        }
    }

    private fun prepareWithMasterKey(
        envelope: LocalBackupEnvelope,
        masterKey: ByteArray
    ): PreparedRestore {
        return try {
            val payload = BackupCrypto.decryptArchive(envelope.archive, masterKey)
            PreparedRestore(envelope.archive, payload, envelope.manifest, masterKey)
        } catch (failure: Exception) {
            masterKey.fill(0)
            throw failure
        }
    }

    suspend fun applyRestore(context: Context, prepared: PreparedRestore): RestoreResult {
        val database = ReminderDatabase.get(context)
        val previousReminders = database.withTransaction { database.reminderDao().getAllSnapshot() }
        val previousPreferences = BackupPreferences.snapshot(context)
        val previousMasterKey = BackupCrypto.loadLocalMasterKey(context)
        val previousManifest = try {
            BackupStateStore.keyManifest(context)
        } catch (failure: Exception) {
            previousMasterKey?.fill(0)
            throw failure
        }

        try {
            database.withTransaction {
                database.reminderDao().replaceAll(prepared.payload.reminders)
            }
            BackupPreferences.restore(context, prepared.payload.preferences)
            BackupCrypto.saveLocalMasterKey(context, prepared.masterKey)
            BackupStateStore.saveManifest(context, prepared.manifest)
        } catch (failure: Exception) {
            try {
                database.withTransaction {
                    database.reminderDao().replaceAll(previousReminders)
                }
            } catch (rollbackFailure: Exception) {
                failure.addSuppressed(rollbackFailure)
            }
            try {
                BackupPreferences.restore(context, previousPreferences)
            } catch (rollbackFailure: Exception) {
                failure.addSuppressed(rollbackFailure)
            }
            try {
                if (previousMasterKey == null) BackupCrypto.removeLocalMasterKey(context)
                else BackupCrypto.saveLocalMasterKey(context, previousMasterKey)
            } catch (rollbackFailure: Exception) {
                failure.addSuppressed(rollbackFailure)
            }
            try {
                BackupStateStore.restoreManifest(context, previousManifest)
            } catch (rollbackFailure: Exception) {
                failure.addSuppressed(rollbackFailure)
            }
            throw failure
        } finally {
            previousMasterKey?.fill(0)
        }

        val idsToCancel = (previousReminders.map { it.id } + prepared.payload.reminders.map { it.id }).distinct()
        idsToCancel.forEach { reminderId ->
            ReminderScheduler.cancel(context, reminderId)
            AlarmPlaybackService.stop(context, reminderId)
            context.getSystemService(NotificationManager::class.java).apply {
                cancel(reminderId.toInt())
                cancel(reminderId.toInt() + 600000)
            }
        }
        context.getSharedPreferences("reminder_settings", Context.MODE_PRIVATE)
            .edit()
            .putStringSet(AppPreferencesState.RINGING_REMINDER_IDS_KEY, emptySet())
            .apply()
        AppPreferencesState.refreshRingingReminders(context)

        val now = System.currentTimeMillis()
        var unscheduled = 0
        prepared.payload.reminders.forEach { reminder ->
            if (reminder.active && !reminder.completed &&
                (reminder.snoozedUntil ?: reminder.scheduledAt) > now &&
                !ReminderScheduler.schedule(context, reminder)
            ) {
                unscheduled++
            }
        }
        BackupStateStore.setBackupEnabled(context, BackupStateStore.backupReady(context))
        BackupStateStore.setStatus(context, "SUCCESS")
        return RestoreResult(prepared.payload.reminders.size, unscheduled)
    }
}
