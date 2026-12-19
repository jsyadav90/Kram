package com.offline.reminder

import com.offline.reminder.backup.BackupCrypto
import com.offline.reminder.backup.BackupPreference
import com.offline.reminder.backup.BackupRecoveryQuestion
import com.offline.reminder.backup.LocalBackupStorage
import com.offline.reminder.data.ReminderEntity
import java.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupCryptoTest {
    @Test
    fun anyTwoOfThreeAnswersRecoverTheSameKey() {
        val created = newCreated()
        val answers = listOf("private answer one", "private answer two", "private answer three")
        val pairs = listOf(listOf(1, 2), listOf(1, 3), listOf(2, 3))

        pairs.forEach { pair ->
            val recovered = BackupCrypto.unlockWithRecoveryAnswers(
                created.manifest,
                pair.associateWith { answers[it - 1].toCharArray() }
            )
            assertTrue(created.masterKey.contentEquals(recovered))
            recovered.fill(0)
        }

        val withWrongThird = mapOf(
            1 to answers[0].toCharArray(),
            2 to answers[1].toCharArray(),
            3 to "incorrect answer".toCharArray()
        )
        val recovered = BackupCrypto.unlockWithRecoveryAnswers(created.manifest, withWrongThird)
        assertTrue(created.masterKey.contentEquals(recovered))
        recovered.fill(0)
        created.masterKey.fill(0)
    }

    @Test
    fun twoConfiguredQuestionsRequireBothAnswers() {
        val answers = listOf("only answer one", "only answer two")
        val created = BackupCrypto.createKey(
            "correct-passkey".toCharArray(),
            questions(answers)
        )

        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.unlockWithRecoveryAnswers(
                created.manifest,
                mapOf(1 to answers[0].toCharArray())
            )
        }
        val recovered = BackupCrypto.unlockWithRecoveryAnswers(
            created.manifest,
            mapOf(1 to answers[0].toCharArray(), 2 to answers[1].toCharArray())
        )
        assertTrue(created.masterKey.contentEquals(recovered))
        recovered.fill(0)
        created.masterKey.fill(0)
    }

    @Test
    fun answerNormalizationAndPasskeyRotationPreserveRecovery() {
        val created = newCreated()
        val updated = BackupCrypto.rewrapPassphrase(
            created.manifest,
            created.masterKey,
            "new-passkey-123".toCharArray()
        )

        assertThrows(Exception::class.java) {
            BackupCrypto.unlockWithPassphrase(updated, "correct-passkey".toCharArray())
        }
        val recoveredByPasskey =
            BackupCrypto.unlockWithPassphrase(updated, "new-passkey-123".toCharArray())
        assertTrue(created.masterKey.contentEquals(recoveredByPasskey))
        recoveredByPasskey.fill(0)

        val recoveredByAnswers = BackupCrypto.unlockWithRecoveryAnswers(
            updated,
            mapOf(
                1 to "  PRIVATE   ANSWER ONE ".toCharArray(),
                3 to "private answer three".toCharArray()
            )
        )
        assertTrue(created.masterKey.contentEquals(recoveredByAnswers))
        recoveredByAnswers.fill(0)
        created.masterKey.fill(0)
    }

    @Test
    fun recoveryQuestionsCanBeChangedAfterUnlockingWithTheCurrentAnswers() {
        val created = newCreated()
        val changed = BackupCrypto.rewrapRecoveryQuestions(
            created.manifest,
            created.masterKey,
            questions(listOf("replacement answer one", "replacement answer two"))
        )

        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.unlockWithRecoveryAnswers(
                changed,
                mapOf(
                    1 to "private answer one".toCharArray(),
                    2 to "private answer two".toCharArray()
                )
            )
        }
        val recovered = BackupCrypto.unlockWithRecoveryAnswers(
            changed,
            mapOf(
                1 to "replacement answer one".toCharArray(),
                2 to "replacement answer two".toCharArray()
            )
        )
        assertTrue(created.masterKey.contentEquals(recovered))
        recovered.fill(0)
        created.masterKey.fill(0)
    }

    @Test
    fun legacyManifestPassphraseFieldsRemainReadable() {
        val created = newCreated()
        val legacyManifest = created.manifest.copy(
            recoveryNonce = encode(ByteArray(12)),
            recoveryWrappedMasterKey = encode(ByteArray(48))
        )
        val roundTripped = BackupCrypto.decodeManifest(BackupCrypto.encodeManifest(legacyManifest))
        val recovered = BackupCrypto.unlockWithPassphrase(roundTripped, "correct-passkey".toCharArray())

        assertTrue(created.masterKey.contentEquals(recovered))
        recovered.fill(0)
        created.masterKey.fill(0)
    }

    @Test
    fun encryptedArchiveRoundTripsAndDetectsTampering() {
        val created = newCreated()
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
        val corrupted = archive.copy(ciphertext = encode(ciphertext))
        assertThrows(Exception::class.java) { BackupCrypto.decryptArchive(corrupted, created.masterKey) }
        assertThrows(Exception::class.java) {
            BackupCrypto.decryptArchive(archive.copy(createdAt = archive.createdAt + 1), created.masterKey)
        }
        created.masterKey.fill(0)
        ciphertext.fill(0)
    }

    @Test
    fun localBackupEnvelopeRoundTripsAndRejectsMismatchedKeyMetadata() {
        val created = newCreated()
        val archive = BackupCrypto.encryptArchive(
            masterKey = created.masterKey,
            reminders = emptyList(),
            preferences = emptyList(),
            appVersion = "1.0.3",
            keyId = created.manifest.keyId
        )

        val decoded = LocalBackupStorage.decode(LocalBackupStorage.encode(created.manifest, archive))

        assertEquals(created.manifest, decoded.manifest)
        assertEquals(archive, decoded.archive)
        assertThrows(IllegalArgumentException::class.java) {
            LocalBackupStorage.encode(created.manifest.copy(keyId = "different-key"), archive)
        }
        created.masterKey.fill(0)
    }

    @Test
    fun passkeyLengthIsLimitedToSixThroughEighteenCharacters() {
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.createKey("12345".toCharArray(), questions())
        }
        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.createKey("1234567890123456789".toCharArray(), questions())
        }

        val created = BackupCrypto.createKey("123456789012345678".toCharArray(), questions())
        assertEquals(32, created.masterKey.size)
        created.masterKey.fill(0)
    }

    private fun newCreated() = BackupCrypto.createKey(
        "correct-passkey".toCharArray(),
        questions(listOf("private answer one", "private answer two", "private answer three"))
    )

    private fun questions(answers: List<String> = listOf("private answer one", "private answer two")) =
        answers.mapIndexed { index, answer ->
            BackupRecoveryQuestion("Private recovery question ${index + 1}", answer.toCharArray())
        }

    private fun encode(value: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value)
}
