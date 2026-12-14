package com.offline.reminder.security

import android.content.Context
import android.os.SystemClock
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec

object AppLockManager {
    private const val PREFERENCES = "app_lock"
    private const val RECORD_KEY = "credential_record"
    private const val TIMEOUT_KEY = "timeout_minutes"
    private const val KEY_ALIAS = "kram_app_lock_record"
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32
    private const val ITERATIONS = 600_000
    private const val GCM_TAG_BITS = 128

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).contains(RECORD_KEY)

    fun timeoutMinutes(context: Context): Int =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getInt(TIMEOUT_KEY, 1)
            .takeIf { it in setOf(0, 1, 5, 15) } ?: 1

    fun setTimeoutMinutes(context: Context, minutes: Int) {
        require(minutes in setOf(0, 1, 5, 15))
        check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putInt(TIMEOUT_KEY, minutes).commit()) {
            "Could not save the app lock timeout."
        }
    }

    fun enable(context: Context, password: CharArray) {
        require(password.size >= 8) { "Use at least 8 characters for the app lock password." }
        var salt: ByteArray? = null
        var hash: ByteArray? = null
        var plaintext: ByteArray? = null
        var encrypted: ByteArray? = null
        var record: ByteArray? = null
        try {
            val generatedSalt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
            salt = generatedSalt
            val generatedHash = deriveHash(password, generatedSalt)
            hash = generatedHash
            val verifier = ByteBuffer.allocate(SALT_BYTES + HASH_BYTES).put(generatedSalt).put(generatedHash).array()
            plaintext = verifier
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encryptedVerifier = cipher.doFinal(verifier)
            encrypted = encryptedVerifier
            val iv = cipher.iv
            val credentialRecord = ByteBuffer.allocate(4 + iv.size + encryptedVerifier.size)
                .putInt(iv.size)
                .put(iv)
                .put(encryptedVerifier)
                .array()
            record = credentialRecord
            check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit().putString(RECORD_KEY, Base64.encodeToString(credentialRecord, Base64.NO_WRAP)).commit()) {
                "Could not securely save the app lock credential."
            }
        } finally {
            salt?.fill(0)
            hash?.fill(0)
            plaintext?.fill(0)
            encrypted?.fill(0)
            record?.fill(0)
        }
    }

    fun verify(context: Context, password: CharArray): Boolean {
        val encoded = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(RECORD_KEY, null) ?: return false
        var record: ByteArray? = null
        var iv: ByteArray? = null
        var ciphertext: ByteArray? = null
        var plaintext: ByteArray? = null
        var salt: ByteArray? = null
        var expectedHash: ByteArray? = null
        var actualHash: ByteArray? = null
        return try {
            val credentialRecord = Base64.decode(encoded, Base64.NO_WRAP)
            record = credentialRecord
            require(credentialRecord.size > 4) { "The saved app lock credential is invalid." }
            val buffer = ByteBuffer.wrap(credentialRecord)
            val ivLength = buffer.int
            require(ivLength == 12 && buffer.remaining() > ivLength) {
                "The saved app lock credential is invalid."
            }
            val ivBytes = ByteArray(ivLength).also(buffer::get)
            iv = ivBytes
            val encryptedVerifier = ByteArray(buffer.remaining()).also(buffer::get)
            ciphertext = encryptedVerifier
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, ivBytes))
            val verifier = cipher.doFinal(encryptedVerifier)
            plaintext = verifier
            require(verifier.size == SALT_BYTES + HASH_BYTES) {
                "The saved app lock credential is invalid."
            }
            val saltBytes = verifier.copyOfRange(0, SALT_BYTES)
            salt = saltBytes
            val expected = verifier.copyOfRange(SALT_BYTES, verifier.size)
            expectedHash = expected
            val actual = deriveHash(password, saltBytes)
            actualHash = actual
            MessageDigest.isEqual(expected, actual)
        } finally {
            record?.fill(0)
            iv?.fill(0)
            ciphertext?.fill(0)
            plaintext?.fill(0)
            salt?.fill(0)
            expectedHash?.fill(0)
            actualHash?.fill(0)
        }
    }

    fun changePassword(context: Context, currentPassword: CharArray, newPassword: CharArray) {
        require(verify(context, currentPassword)) { "The current password is incorrect." }
        enable(context, newPassword)
    }

    fun disable(context: Context, currentPassword: CharArray) {
        require(verify(context, currentPassword)) { "The current password is incorrect." }
        check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().remove(RECORD_KEY).commit()) {
            "Could not disable the app lock."
        }
    }

    fun resetAfterDeviceCredential(context: Context) {
        check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().remove(RECORD_KEY).commit()) {
            "Could not reset the app lock."
        }
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun deriveHash(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, ITERATIONS, HASH_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }
}

object AppLockSession {
    var unlocked by mutableStateOf(false)
        private set

    private var backgroundedAt: Long? = null

    fun initialize(context: Context) {
        if (!AppLockManager.isEnabled(context)) {
            unlocked = true
            backgroundedAt = null
        }
    }

    fun onResume(context: Context) {
        if (!AppLockManager.isEnabled(context)) {
            unlocked = true
            backgroundedAt = null
            return
        }
        val pausedAt = backgroundedAt
        if (pausedAt != null) {
            val timeoutMillis = AppLockManager.timeoutMinutes(context) * 60_000L
            if (timeoutMillis == 0L || SystemClock.elapsedRealtime() - pausedAt >= timeoutMillis) {
                unlocked = false
            }
        }
        backgroundedAt = null
    }

    fun onStop(context: Context) {
        if (AppLockManager.isEnabled(context)) backgroundedAt = SystemClock.elapsedRealtime()
    }

    fun unlock() {
        unlocked = true
    }
}
