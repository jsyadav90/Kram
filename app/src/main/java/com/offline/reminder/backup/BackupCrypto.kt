package com.offline.reminder.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.offline.reminder.data.ReminderEntity
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupKeyManifest(
    val formatVersion: Int = 1,
    val keyId: String,
    val updatedAt: Long,
    val passphraseSalt: String,
    val passphraseNonce: String,
    val passphraseWrappedMasterKey: String,
    val recoveryNonce: String,
    val recoveryWrappedMasterKey: String
)

@Serializable
data class BackupArchive(
    val formatVersion: Int = 1,
    val backupId: String,
    val createdAt: Long,
    val appVersion: String,
    val reminderCount: Int,
    val categoryCount: Int = 0,
    val keyId: String,
    val wrappedKeyNonce: String,
    val wrappedDataKey: String,
    val nonce: String,
    val ciphertext: String
)

@Serializable
data class BackupPayload(
    val formatVersion: Int = 1,
    val reminders: List<ReminderEntity>,
    val preferences: List<BackupPreference>
)

@Serializable
data class BackupPreference(
    val key: String,
    val type: String,
    val value: String
)

data class CreatedBackupKey(
    val manifest: BackupKeyManifest,
    val masterKey: ByteArray
)

object BackupCrypto {
    private const val FORMAT_VERSION = 1
    private const val SALT_BYTES = 16
    private const val MASTER_KEY_BYTES = 32
    private const val GCM_NONCE_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val PBKDF2_ITERATIONS = 600_000
    private const val MIN_PASSPHRASE_LENGTH = 6
    private const val MAX_PASSPHRASE_LENGTH = 18
    private const val MAX_DECOMPRESSED_BYTES = 50 * 1024 * 1024
    private const val LOCAL_KEY_ALIAS = "MyTick_backup_local_master"
    private const val LOCAL_PREFERENCES = "backup_local_keys"
    private const val LOCAL_MASTER_KEY = "wrapped_master_key"
    private const val LOCAL_AAD = "MyTick local backup key v1"
    private val random = SecureRandom()
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    fun createKey(
        passphrase: CharArray,
        recoveryQuestions: List<BackupRecoveryQuestion>,
        now: Long = System.currentTimeMillis()
    ): CreatedBackupKey {
        require(passphrase.size in MIN_PASSPHRASE_LENGTH..MAX_PASSPHRASE_LENGTH) {
            "Use a backup passphrase from 6 to 18 characters."
        }
        require(recoveryQuestions.size in 2..3) { "Set two or three recovery questions." }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val masterKey = ByteArray(MASTER_KEY_BYTES).also(random::nextBytes)
        var passphraseKey: ByteArray? = null
        var passphraseNonce: ByteArray? = null
        var passphraseWrapped: ByteArray? = null
        var success = false
        try {
            val derivedPassphraseKey = derivePassphraseKey(passphrase, salt)
            passphraseKey = derivedPassphraseKey
            val passphraseWrap = wrap(derivedPassphraseKey, masterKey)
            val passphraseNonceBytes = passphraseWrap.first
            val passphraseWrappedBytes = passphraseWrap.second
            passphraseNonce = passphraseNonceBytes
            passphraseWrapped = passphraseWrappedBytes
            val keyId = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(ByteArray(16).also(random::nextBytes))
            val recoveryMetadata = QuestionAnswerRecovery.create(masterKey, keyId, recoveryQuestions)
            val manifest = BackupKeyManifest(
                keyId = keyId,
                updatedAt = now,
                passphraseSalt = encode(salt),
                passphraseNonce = encode(passphraseNonceBytes),
                passphraseWrappedMasterKey = encode(passphraseWrappedBytes),
                recoveryNonce = QuestionAnswerRecovery.MANIFEST_MARKER,
                recoveryWrappedMasterKey = recoveryMetadata
            )
            success = true
            return CreatedBackupKey(manifest, masterKey)
        } finally {
            salt.fill(0)
            passphraseKey?.fill(0)
            passphraseNonce?.fill(0)
            passphraseWrapped?.fill(0)
            if (!success) masterKey.fill(0)
        }
    }

    fun unlockWithPassphrase(manifest: BackupKeyManifest, passphrase: CharArray): ByteArray {
        require(manifest.formatVersion == FORMAT_VERSION) { "This backup key version is not supported." }
        val salt = decode(manifest.passphraseSalt)
        var key: ByteArray? = null
        var nonce: ByteArray? = null
        var wrappedMasterKey: ByteArray? = null
        return try {
            val derivedKey = derivePassphraseKey(passphrase, salt)
            key = derivedKey
            val nonceBytes = decode(manifest.passphraseNonce)
            nonce = nonceBytes
            val wrappedBytes = decode(manifest.passphraseWrappedMasterKey)
            wrappedMasterKey = wrappedBytes
            unwrap(derivedKey, nonceBytes, wrappedBytes)
        } finally {
            salt.fill(0)
            key?.fill(0)
            nonce?.fill(0)
            wrappedMasterKey?.fill(0)
        }
    }

    fun recoveryQuestions(manifest: BackupKeyManifest): List<BackupRecoveryPrompt> =
        QuestionAnswerRecovery.questions(manifest)

    fun unlockWithRecoveryAnswers(
        manifest: BackupKeyManifest,
        answers: Map<Int, CharArray>
    ): ByteArray {
        require(manifest.formatVersion == FORMAT_VERSION) { "This backup key version is not supported." }
        return QuestionAnswerRecovery.unlock(manifest, answers)
    }

    fun hasRecoveryQuestions(manifest: BackupKeyManifest): Boolean =
        QuestionAnswerRecovery.supports(manifest)

    fun rewrapRecoveryQuestions(
        manifest: BackupKeyManifest,
        masterKey: ByteArray,
        questions: List<BackupRecoveryQuestion>,
        now: Long = System.currentTimeMillis()
    ): BackupKeyManifest {
        require(masterKey.size == MASTER_KEY_BYTES) { "The backup key is invalid." }
        val recoveryMetadata = QuestionAnswerRecovery.create(masterKey, manifest.keyId, questions)
        return manifest.copy(
            updatedAt = now,
            recoveryNonce = QuestionAnswerRecovery.MANIFEST_MARKER,
            recoveryWrappedMasterKey = recoveryMetadata
        )
    }

    fun rewrapPassphrase(
        manifest: BackupKeyManifest,
        masterKey: ByteArray,
        passphrase: CharArray,
        now: Long = System.currentTimeMillis()
    ): BackupKeyManifest {
        require(passphrase.size in MIN_PASSPHRASE_LENGTH..MAX_PASSPHRASE_LENGTH) {
            "Use a backup passphrase from 6 to 18 characters."
        }
        require(masterKey.size == MASTER_KEY_BYTES)
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        var key: ByteArray? = null
        var nonce: ByteArray? = null
        var wrapped: ByteArray? = null
        try {
            val derivedKey = derivePassphraseKey(passphrase, salt)
            key = derivedKey
            val result = wrap(derivedKey, masterKey)
            val nonceBytes = result.first
            val wrappedBytes = result.second
            nonce = nonceBytes
            wrapped = wrappedBytes
            return manifest.copy(
                updatedAt = now,
                passphraseSalt = encode(salt),
                passphraseNonce = encode(nonceBytes),
                passphraseWrappedMasterKey = encode(wrappedBytes)
            )
        } finally {
            salt.fill(0)
            key?.fill(0)
            nonce?.fill(0)
            wrapped?.fill(0)
        }
    }

    fun encryptArchive(
        masterKey: ByteArray,
        reminders: List<ReminderEntity>,
        preferences: List<BackupPreference>,
        appVersion: String,
        now: Long = System.currentTimeMillis(),
        keyId: String
    ): BackupArchive {
        require(masterKey.size == MASTER_KEY_BYTES)
        require(reminders.map { it.id }.distinct().size == reminders.size) {
            "The reminder snapshot contains duplicate IDs."
        }
        val backupId = Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also(random::nextBytes))
        val payload = BackupPayload(reminders = reminders, preferences = preferences)
        val payloadBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
        var compressed: ByteArray? = null
        var dataKey: ByteArray? = null
        var wrappedKeyNonce: ByteArray? = null
        var wrappedDataKey: ByteArray? = null
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            compressed = gzip(payloadBytes)
            val generatedDataKey = ByteArray(MASTER_KEY_BYTES).also(random::nextBytes)
            dataKey = generatedDataKey
            val wrappedKey = wrap(masterKey, generatedDataKey)
            wrappedKeyNonce = wrappedKey.first
            wrappedDataKey = wrappedKey.second
            val generatedNonce = ByteArray(GCM_NONCE_BYTES).also(random::nextBytes)
            nonce = generatedNonce
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.ENCRYPT_MODE,
                SecretKeySpec(generatedDataKey, "AES"),
                GCMParameterSpec(GCM_TAG_BITS, generatedNonce)
            )
            cipher.updateAAD(archiveAad(backupId, now, appVersion, reminders.size, 0, keyId))
            val encryptedPayload = cipher.doFinal(compressed)
            ciphertext = encryptedPayload
            return BackupArchive(
                backupId = backupId,
                createdAt = now,
                appVersion = appVersion,
                reminderCount = reminders.size,
                keyId = keyId,
                wrappedKeyNonce = encode(wrappedKey.first),
                wrappedDataKey = encode(wrappedKey.second),
                nonce = encode(generatedNonce),
                ciphertext = encode(encryptedPayload)
            )
        } finally {
            payloadBytes.fill(0)
            compressed?.fill(0)
            dataKey?.fill(0)
            wrappedKeyNonce?.fill(0)
            wrappedDataKey?.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
        }
    }

    fun decryptArchive(archive: BackupArchive, masterKey: ByteArray): BackupPayload {
        require(archive.formatVersion == FORMAT_VERSION) { "This backup format version is not supported." }
        require(masterKey.size == MASTER_KEY_BYTES) { "The backup key is invalid." }
        require(archive.reminderCount >= 0 && archive.categoryCount >= 0) { "Backup metadata is invalid." }
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        var wrappedKeyNonce: ByteArray? = null
        var wrappedDataKey: ByteArray? = null
        var aad: ByteArray? = null
        var dataKey: ByteArray? = null
        var compressed: ByteArray? = null
        var payloadBytes: ByteArray? = null
        val payload: BackupPayload
        try {
            val archiveNonce = decode(archive.nonce)
            nonce = archiveNonce
            require(archiveNonce.size == GCM_NONCE_BYTES) { "Backup encryption metadata is invalid." }
            val encryptedPayload = decode(archive.ciphertext)
            ciphertext = encryptedPayload
            val keyNonce = decode(archive.wrappedKeyNonce)
            wrappedKeyNonce = keyNonce
            val wrappedKey = decode(archive.wrappedDataKey)
            wrappedDataKey = wrappedKey
            val additionalData = archiveAad(
                archive.backupId,
                archive.createdAt,
                archive.appVersion,
                archive.reminderCount,
                archive.categoryCount,
                archive.keyId
            )
            aad = additionalData
            val unwrapped = unwrap(masterKey, keyNonce, wrappedKey)
            dataKey = unwrapped
            require(unwrapped.size == MASTER_KEY_BYTES) { "The backup data key is invalid." }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(unwrapped, "AES"), GCMParameterSpec(GCM_TAG_BITS, archiveNonce))
            cipher.updateAAD(additionalData)
            compressed = cipher.doFinal(encryptedPayload)
            payloadBytes = gunzipBounded(compressed)
            payload = try {
                json.decodeFromString<BackupPayload>(payloadBytes.toString(Charsets.UTF_8))
            } catch (failure: SerializationException) {
                throw IllegalArgumentException("The decrypted backup contents are invalid.", failure)
            }
        } finally {
            nonce?.fill(0)
            ciphertext?.fill(0)
            wrappedKeyNonce?.fill(0)
            wrappedDataKey?.fill(0)
            aad?.fill(0)
            dataKey?.fill(0)
            compressed?.fill(0)
            payloadBytes?.fill(0)
        }
        require(payload.formatVersion == FORMAT_VERSION) { "The backup data version is not supported." }
        require(payload.reminders.size == archive.reminderCount) { "Backup reminder metadata does not match its contents." }
        require(payload.reminders.all { it.title.isNotBlank() }) { "The backup contains an invalid reminder." }
        require(payload.reminders.map { it.id }.distinct().size == payload.reminders.size) {
            "The backup contains duplicate reminders."
        }
        return payload
    }

    fun encodeManifest(manifest: BackupKeyManifest): String = json.encodeToString(manifest)

    fun decodeManifest(value: String): BackupKeyManifest =
        json.decodeFromString<BackupKeyManifest>(value).also {
            require(it.formatVersion == FORMAT_VERSION) { "This backup key version is not supported." }
        }

    fun encodeArchive(archive: BackupArchive): String = json.encodeToString(archive)

    fun decodeArchive(value: String): BackupArchive =
        json.decodeFromString<BackupArchive>(value).also {
            require(it.formatVersion == FORMAT_VERSION) { "This backup format version is not supported." }
        }

    fun saveLocalKey(context: Context, masterKey: ByteArray) {
        require(masterKey.size == MASTER_KEY_BYTES)
        var wrappedMaster: ByteArray? = null
        try {
            wrappedMaster = encryptLocal(masterKey)
            check(context.getSharedPreferences(LOCAL_PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString(LOCAL_MASTER_KEY, encode(wrappedMaster))
                .remove("wrapped_recovery_code")
                .commit()) { "Could not safely save the local backup key." }
        } finally {
            wrappedMaster?.fill(0)
        }
    }

    fun saveLocalMasterKey(context: Context, masterKey: ByteArray) {
        require(masterKey.size == MASTER_KEY_BYTES)
        var wrappedMaster: ByteArray? = null
        try {
            wrappedMaster = encryptLocal(masterKey)
            check(context.getSharedPreferences(LOCAL_PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString(LOCAL_MASTER_KEY, encode(wrappedMaster))
                .remove("wrapped_recovery_code")
                .commit()) { "Could not safely save local backup key." }
        } finally {
            wrappedMaster?.fill(0)
        }
    }

    fun removeLocalMasterKey(context: Context) {
        check(context.getSharedPreferences(LOCAL_PREFERENCES, Context.MODE_PRIVATE)
            .edit().remove(LOCAL_MASTER_KEY).commit()) { "Could not remove the local backup key." }
        BackupPassphraseReminderScheduler.refresh(context)
    }

    fun hasLocalMasterKey(context: Context): Boolean =
        context.getSharedPreferences(LOCAL_PREFERENCES, Context.MODE_PRIVATE).contains(LOCAL_MASTER_KEY)

    fun loadLocalMasterKey(context: Context): ByteArray? =
        context.getSharedPreferences(LOCAL_PREFERENCES, Context.MODE_PRIVATE)
            .getString(LOCAL_MASTER_KEY, null)?.let { decryptLocal(decode(it)) }

    fun clearLocalKeys(context: Context) {
        check(context.getSharedPreferences(LOCAL_PREFERENCES, Context.MODE_PRIVATE)
            .edit().remove(LOCAL_MASTER_KEY).remove("wrapped_recovery_code").commit()) {
            "Could not remove local backup key material."
        }
        BackupPassphraseReminderScheduler.refresh(context)
    }

    private fun archiveAad(
        id: String,
        createdAt: Long,
        appVersion: String,
        reminderCount: Int,
        categoryCount: Int,
        keyId: String
    ) = "MyTick-backup|$FORMAT_VERSION|$id|$createdAt|$appVersion|$reminderCount|$categoryCount|$keyId"
        .toByteArray(Charsets.UTF_8)

    private fun derivePassphraseKey(passphrase: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, MASTER_KEY_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun wrap(key: ByteArray, value: ByteArray): Pair<ByteArray, ByteArray> {
        require(key.size == MASTER_KEY_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.iv.copyOf() to cipher.doFinal(value)
    }

    private fun unwrap(key: ByteArray, nonce: ByteArray, ciphertext: ByteArray): ByteArray {
        require(key.size == MASTER_KEY_BYTES && nonce.size == GCM_NONCE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        return cipher.doFinal(ciphertext)
    }

    private fun gzip(bytes: ByteArray): ByteArray =
        ByteArrayOutputStream().use { output ->
            GZIPOutputStream(output).use { it.write(bytes) }
            output.toByteArray()
        }

    private fun gunzipBounded(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { input ->
            ByteArrayOutputStream().use { output ->
                val buffer = ByteArray(8192)
                try {
                    var total = 0
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        require(total <= MAX_DECOMPRESSED_BYTES) { "The decompressed backup is too large." }
                        output.write(buffer, 0, read)
                    }
                    output.toByteArray()
                } finally {
                    buffer.fill(0)
                }
            }
        }

    private fun encryptLocal(bytes: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, localKey())
        cipher.updateAAD(LOCAL_AAD.toByteArray(Charsets.UTF_8))
        val ciphertext = cipher.doFinal(bytes)
        return ByteBuffer.allocate(cipher.iv.size + ciphertext.size).put(cipher.iv).put(ciphertext).array()
            .also { ciphertext.fill(0) }
    }

    private fun decryptLocal(record: ByteArray): ByteArray {
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        return try {
            require(record.size > GCM_NONCE_BYTES) { "Local backup recovery data is invalid." }
            val nonceBytes = record.copyOfRange(0, GCM_NONCE_BYTES)
            nonce = nonceBytes
            val ciphertextBytes = record.copyOfRange(GCM_NONCE_BYTES, record.size)
            ciphertext = ciphertextBytes
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                localKey(),
                GCMParameterSpec(GCM_TAG_BITS, nonceBytes)
            )
            cipher.updateAAD(LOCAL_AAD.toByteArray(Charsets.UTF_8))
            cipher.doFinal(ciphertextBytes)
        } finally {
            record.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
        }
    }

    private fun localKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(LOCAL_KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                LOCAL_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun decode(value: String): ByteArray = Base64.getUrlDecoder().decode(value)
}
