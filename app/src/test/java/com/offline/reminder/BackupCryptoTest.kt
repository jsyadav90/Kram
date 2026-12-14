package com.offline.reminder

import com.offline.reminder.backup.BackupCrypto
import com.offline.reminder.backup.BackupPreference
import com.offline.reminder.data.ReminderEntity
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {
    @Test
    fun passphraseAndRecoveryCodeUnlockTheSameKey() {
        val recoveryCode = BackupCrypto.generateRecoveryCode()
        val created = BackupCrypto.createKey("correct horse battery".toCharArray(), recoveryCode)

        assertTrue(created.masterKey.contentEquals(
            BackupCrypto.unlockWithPassphrase(created.manifest, "correct horse battery".toCharArray())
        ))
        assertTrue(created.masterKey.contentEquals(
            BackupCrypto.unlockWithRecoveryCode(created.manifest, recoveryCode)
        ))
        assertThrows(Exception::class.java) {
            BackupCrypto.unlockWithRecoveryCode(created.manifest, BackupCrypto.generateRecoveryCode())
        }

        created.masterKey.fill(0)
    }

    @Test
    fun passphraseCanBeRotatedWithoutChangingTheRecoveryCode() {
        val recoveryCode = BackupCrypto.generateRecoveryCode()
        val created = BackupCrypto.createKey("first passphrase value".toCharArray(), recoveryCode)
        val updated = BackupCrypto.rewrapPassphrase(
            created.manifest,
            created.masterKey,
            "second passphrase value".toCharArray()
        )

        assertThrows(Exception::class.java) {
            BackupCrypto.unlockWithPassphrase(updated, "first passphrase value".toCharArray())
        }
        assertTrue(created.masterKey.contentEquals(
            BackupCrypto.unlockWithPassphrase(updated, "second passphrase value".toCharArray())
        ))
        assertTrue(created.masterKey.contentEquals(
            BackupCrypto.unlockWithRecoveryCode(updated, recoveryCode)
        ))

        created.masterKey.fill(0)
    }

    @Test
    fun encryptedArchiveRoundTripsAndDetectsTampering() {
        val recoveryCode = BackupCrypto.generateRecoveryCode()
        val created = BackupCrypto.createKey("correct horse battery".toCharArray(), recoveryCode)
        val reminder = ReminderEntity(
            id = 42L,
            title = "Dentist",
            scheduledAt = 1_800_000_000_000L,
            timezone = "UTC",
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_000_000L
        )
        val archive = BackupCrypto.encryptArchive(
            masterKey = created.masterKey,
            reminders = listOf(reminder),
            preferences = listOf(BackupPreference("dark", "BOOLEAN", "true")),
            appVersion = "1.0",
            keyId = created.manifest.keyId
        )

        val restored = BackupCrypto.decryptArchive(archive, created.masterKey)
        assertEquals(listOf(reminder), restored.reminders)
        assertEquals(listOf(BackupPreference("dark", "BOOLEAN", "true")), restored.preferences)

        val ciphertext = Base64.getUrlDecoder().decode(archive.ciphertext)
        ciphertext[0] = (ciphertext[0].toInt() xor 1).toByte()
        val corrupted = archive.copy(ciphertext = Base64.getUrlEncoder().withoutPadding().encodeToString(ciphertext))
        assertThrows(Exception::class.java) { BackupCrypto.decryptArchive(corrupted, created.masterKey) }
        assertThrows(Exception::class.java) {
            BackupCrypto.decryptArchive(archive.copy(createdAt = archive.createdAt + 1), created.masterKey)
        }
        created.masterKey.fill(0)
        ciphertext.fill(0)
    }
}
