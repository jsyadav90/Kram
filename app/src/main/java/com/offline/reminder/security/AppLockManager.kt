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
    private const val PIN_RECORD_KEY = "pin_record"
    private const val PATTERN_RECORD_KEY = "pattern_record"
    private const val BIOMETRIC_METHOD_KEY = "biometric_method"
    private const val PREFERRED_METHOD_KEY = "preferred_method"
    private const val TIMEOUT_KEY = "timeout_minutes"
    private const val KEY_ALIAS = "MyTick_app_lock_record"
    private const val SALT_BYTES = 16
    private const val HASH_BYTES = 32
    private const val ITERATIONS = 600_000
    private const val GCM_TAG_BITS = 128

    fun isEnabled(context: Context): Boolean = hasPassword(context)

    fun hasPassword(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).contains(RECORD_KEY)

    fun hasPin(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).contains(PIN_RECORD_KEY)

    fun hasPattern(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).contains(PATTERN_RECORD_KEY)

    fun hasDeviceAuthentication(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(BIOMETRIC_METHOD_KEY, null)
            ?.let { it == "DEVICE" || it == "FACE" || it == "FINGERPRINT" } == true

    fun preferredUnlockMethod(context: Context): String {
        val saved = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(PREFERRED_METHOD_KEY, null)
        return saved?.takeIf { isUnlockMethodAvailable(context, it) } ?: "PASSWORD"
    }

    fun setPreferredUnlockMethod(context: Context, method: String) {
        require(method in setOf("PASSWORD", "PIN", "PATTERN", "BIOMETRIC"))
        require(isUnlockMethodAvailable(context, method)) { "That unlock method is not set up." }
        check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit().putString(PREFERRED_METHOD_KEY, method).commit()) {
            "Could not save the preferred app lock method."
        }
    }

    private fun isUnlockMethodAvailable(context: Context, method: String): Boolean = when (method) {
        "PASSWORD" -> hasPassword(context)
        "PIN" -> hasPin(context)
        "PATTERN" -> hasPattern(context)
        "BIOMETRIC" -> hasDeviceAuthentication(context)
        else -> false
    }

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
        storeCredential(context, RECORD_KEY, password)
    }

    fun verify(context: Context, password: CharArray): Boolean =
        verifyCredential(context, RECORD_KEY, password)

    fun changePassword(context: Context, currentPassword: CharArray, newPassword: CharArray) {
        require(verify(context, currentPassword)) { "The current password is incorrect." }
        enable(context, newPassword)
    }

    fun setPin(context: Context, pin: CharArray) {
        require(isValidPin(pin)) { "The PIN must contain 6 to 12 digits." }
        storeCredential(context, PIN_RECORD_KEY, pin)
        setPreferredUnlockMethod(context, "PIN")
    }

    fun verifyPin(context: Context, pin: CharArray): Boolean =
        isValidPin(pin) && verifyCredential(context, PIN_RECORD_KEY, pin)

    fun clearPin(context: Context) = clearCredential(context, PIN_RECORD_KEY, "PIN")

    fun isValidPin(pin: CharArray): Boolean =
        pin.size in 6..12 && pin.all { it in '0'..'9' }

    fun setPattern(context: Context, pattern: IntArray) {
        require(isValidPattern(pattern)) { "Use at least 4 different dots for the pattern." }
        val encoded = pattern.joinToString(",").toCharArray()
        try {
            storeCredential(context, PATTERN_RECORD_KEY, encoded)
            setPreferredUnlockMethod(context, "PATTERN")
        } finally {
            encoded.fill('\u0000')
        }
    }

    fun verifyPattern(context: Context, pattern: IntArray): Boolean {
        if (!isValidPattern(pattern)) return false
        val encoded = pattern.joinToString(",").toCharArray()
        return try {
            verifyCredential(context, PATTERN_RECORD_KEY, encoded)
        } finally {
            encoded.fill('\u0000')
        }
    }

    fun clearPattern(context: Context) = clearCredential(context, PATTERN_RECORD_KEY, "PATTERN")

    fun isValidPattern(pattern: IntArray): Boolean =
        pattern.size in 4..9 && pattern.all { it in 0..8 } && pattern.toSet().size == pattern.size

    fun setDeviceAuthenticationEnabled(context: Context) {
        check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .putString(BIOMETRIC_METHOD_KEY, "DEVICE")
            .putString(PREFERRED_METHOD_KEY, "BIOMETRIC")
            .commit()) {
            "Could not save the device authentication setting."
        }
    }

    fun clearDeviceAuthentication(context: Context) {
        val editor = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .remove(BIOMETRIC_METHOD_KEY)
        if (preferredUnlockMethod(context) == "BIOMETRIC") editor.remove(PREFERRED_METHOD_KEY)
        check(editor.commit()) {
            "Could not remove the device authentication setting."
        }
    }

    private fun clearCredential(context: Context, recordKey: String, method: String) {
        val editor = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .remove(recordKey)
        if (preferredUnlockMethod(context) == method) editor.remove(PREFERRED_METHOD_KEY)
        check(editor.commit()) { "Could not remove the app lock credential." }
    }

    fun disable(context: Context, currentPassword: CharArray) {
        require(verify(context, currentPassword)) { "The current password is incorrect." }
        clearCredentials(context)
    }

    fun resetAfterDeviceCredential(context: Context) {
        clearCredentials(context)
    }

    private fun clearCredentials(context: Context) {
        check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .edit()
            .remove(RECORD_KEY)
            .remove(PIN_RECORD_KEY)
            .remove(PATTERN_RECORD_KEY)
            .remove(BIOMETRIC_METHOD_KEY)
            .remove(PREFERRED_METHOD_KEY)
            .commit()) {
            "Could not clear the app lock credentials."
        }
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun storeCredential(context: Context, recordKey: String, credential: CharArray) {
        var salt: ByteArray? = null
        var hash: ByteArray? = null
        var plaintext: ByteArray? = null
        var encrypted: ByteArray? = null
        var record: ByteArray? = null
        try {
            val generatedSalt = ByteArray(SALT_BYTES).also(SecureRandom()::nextBytes)
            salt = generatedSalt
            val generatedHash = deriveHash(credential, generatedSalt)
            hash = generatedHash
            val verifier = ByteBuffer.allocate(SALT_BYTES + HASH_BYTES)
                .put(generatedSalt)
                .put(generatedHash)
                .array()
            plaintext = verifier
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val encryptedVerifier = cipher.doFinal(verifier)
            encrypted = encryptedVerifier
            val credentialRecord = ByteBuffer.allocate(4 + cipher.iv.size + encryptedVerifier.size)
                .putInt(cipher.iv.size)
                .put(cipher.iv)
                .put(encryptedVerifier)
                .array()
            record = credentialRecord
            check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
                .edit()
                .putString(recordKey, Base64.encodeToString(credentialRecord, Base64.NO_WRAP))
                .commit()) {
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

    private fun verifyCredential(context: Context, recordKey: String, credential: CharArray): Boolean {
        val encoded = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(recordKey, null) ?: return false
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
            val actual = deriveHash(credential, saltBytes)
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
