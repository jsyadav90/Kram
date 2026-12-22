package com.offline.reminder.backup

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import org.json.JSONObject

data class BackupSecurityQuestion(val id: String, val prompt: String)

object BackupSecurityQuestions {
    val availableQuestions = listOf(
        BackupSecurityQuestion("first_school", "What was the name of your first school?"),
        BackupSecurityQuestion("first_pet", "What was the name of your first pet?"),
        BackupSecurityQuestion("childhood_nickname", "What was your childhood nickname?"),
        BackupSecurityQuestion("birth_city", "In which city were you born?")
    )

    private const val PREFERENCES = "backup_local_keys"
    private const val RECORD_KEY = "local_recovery_questions"
    private const val KEY_ALIAS = "MyTick_backup_recovery_questions"
    private const val AAD = "MyTick local recovery questions v1"
    private const val SALT_BYTES = 16
    private const val ANSWER_HASH_BYTES = 32
    private const val ITERATIONS = 600_000
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun hasQuestions(context: Context): Boolean =
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).contains(RECORD_KEY)

    fun getQuestions(context: Context): List<BackupSecurityQuestion> {
        val record = decryptRecord(context)
        return listOf(
            question(record.getString("first_id")),
            question(record.getString("second_id"))
        )
    }

    fun saveAnswers(
        context: Context,
        firstQuestionId: String,
        firstAnswer: CharArray,
        secondQuestionId: String,
        secondAnswer: CharArray
    ) {
        var firstNormalized: CharArray? = null
        var secondNormalized: CharArray? = null
        var combined: CharArray? = null
        var salt: ByteArray? = null
        var answerHash: ByteArray? = null
        var record: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            require(firstQuestionId != secondQuestionId) { "Choose two different security questions." }
            question(firstQuestionId)
            question(secondQuestionId)
            val normalizedFirst = normalize(firstAnswer)
            firstNormalized = normalizedFirst
            val normalizedSecond = normalize(secondAnswer)
            secondNormalized = normalizedSecond
            require(normalizedFirst.size >= 8 && normalizedSecond.size >= 8) {
                "Each answer must contain at least 8 characters."
            }
            val generatedSalt = ByteArray(SALT_BYTES).also(random::nextBytes)
            salt = generatedSalt
            val combinedAnswers =
                "$firstQuestionId\u0000$normalizedFirst\u0000$secondQuestionId\u0000$normalizedSecond".toCharArray()
            combined = combinedAnswers
            val generatedAnswerHash = derive(combinedAnswers, generatedSalt)
            answerHash = generatedAnswerHash
            val recordBytes = JSONObject()
                .put("first_id", firstQuestionId)
                .put("second_id", secondQuestionId)
                .put("salt", Base64.getEncoder().encodeToString(generatedSalt))
                .put("answer_hash", Base64.getEncoder().encodeToString(generatedAnswerHash))
                .toString()
                .toByteArray(Charsets.UTF_8)
            record = recordBytes
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
            val encryptedBytes = cipher.doFinal(recordBytes)
            ciphertext = encryptedBytes
            val encryptedRecord = Base64.getEncoder().encodeToString(cipher.iv + encryptedBytes)
            check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString(RECORD_KEY, encryptedRecord).commit()) {
                "Could not securely save the recovery questions."
            }
        } finally {
            firstAnswer.fill('\u0000')
            secondAnswer.fill('\u0000')
            firstNormalized?.fill('\u0000')
            secondNormalized?.fill('\u0000')
            combined?.fill('\u0000')
            salt?.fill(0)
            answerHash?.fill(0)
            record?.fill(0)
            ciphertext?.fill(0)
        }
    }

    fun verifyAnswers(context: Context, answers: Map<String, CharArray>): Boolean {
        var salt: ByteArray? = null
        var expected: ByteArray? = null
        var actual: ByteArray? = null
        var firstNormalized: CharArray? = null
        var secondNormalized: CharArray? = null
        var combined: CharArray? = null
        return try {
            val record = decryptRecord(context)
            val firstId = record.getString("first_id")
            val secondId = record.getString("second_id")
            val firstAnswer = answers[firstId] ?: return false
            val secondAnswer = answers[secondId] ?: return false
            val saltBytes = Base64.getDecoder().decode(record.getString("salt"))
            salt = saltBytes
            val expectedHash = Base64.getDecoder().decode(record.getString("answer_hash"))
            expected = expectedHash
            val normalizedFirst = normalize(firstAnswer)
            firstNormalized = normalizedFirst
            val normalizedSecond = normalize(secondAnswer)
            secondNormalized = normalizedSecond
            val combinedAnswers = "$firstId\u0000$normalizedFirst\u0000$secondId\u0000$normalizedSecond".toCharArray()
            combined = combinedAnswers
            val actualHash = derive(combinedAnswers, saltBytes)
            actual = actualHash
            MessageDigest.isEqual(expectedHash, actualHash)
        } finally {
            answers.values.forEach { it.fill('\u0000') }
            firstNormalized?.fill('\u0000')
            secondNormalized?.fill('\u0000')
            combined?.fill('\u0000')
            salt?.fill(0)
            expected?.fill(0)
            actual?.fill(0)
        }
    }

    fun clearAfterDeviceAuthentication(context: Context) {
        check(context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit()
            .remove(RECORD_KEY).commit()) {
            "Could not remove the recovery questions."
        }
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) keyStore.deleteEntry(KEY_ALIAS)
    }

    private fun question(id: String): BackupSecurityQuestion =
        availableQuestions.firstOrNull { it.id == id }
            ?: throw IllegalArgumentException("The selected recovery question is invalid.")

    private fun normalize(answer: CharArray): CharArray =
        Normalizer.normalize(String(answer), Normalizer.Form.NFKC)
            .trim()
            .lowercase(Locale.ROOT)
            .toCharArray()

    private fun derive(answer: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(answer, salt, ITERATIONS, ANSWER_HASH_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun decryptRecord(context: Context): JSONObject {
        val encoded = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            .getString(RECORD_KEY, null) ?: throw IllegalStateException("Recovery questions have not been set.")
        var bytes: ByteArray? = null
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        var plaintext: ByteArray? = null
        return try {
            val encryptedRecord = Base64.getDecoder().decode(encoded)
            bytes = encryptedRecord
            require(encryptedRecord.size > 12 + 16) { "The saved recovery questions are invalid." }
            val nonceBytes = encryptedRecord.copyOfRange(0, 12)
            nonce = nonceBytes
            val ciphertextBytes = encryptedRecord.copyOfRange(12, encryptedRecord.size)
            ciphertext = ciphertextBytes
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, nonceBytes))
            cipher.updateAAD(AAD.toByteArray(Charsets.UTF_8))
            val decryptedRecord = cipher.doFinal(ciphertextBytes)
            plaintext = decryptedRecord
            JSONObject(decryptedRecord.toString(Charsets.UTF_8))
        } finally {
            bytes?.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
            plaintext?.fill(0)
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
