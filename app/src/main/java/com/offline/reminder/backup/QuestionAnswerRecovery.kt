package com.offline.reminder.backup

import java.io.IOException
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.Locale
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class BackupRecoveryQuestion(val prompt: String, val answer: CharArray)

data class BackupRecoveryPrompt(val index: Int, val prompt: String)

object QuestionAnswerRecovery {
    const val MANIFEST_MARKER = "MyTick_QA_2_OF_3_V1"
    private const val FORMAT_VERSION = 1
    private const val THRESHOLD = 2
    private const val MIN_ANSWER_LENGTH = 8
    private const val MAX_ANSWER_LENGTH = 128
    private const val SALT_BYTES = 16
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val SHARE_BYTES = 33
    private const val PBKDF2_ITERATIONS = 600_000
    private const val AAD_PREFIX = "MyTick backup question recovery v1"
    private const val MAX_METADATA_BYTES = 32 * 1024
    private val random = SecureRandom()
    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = false
    }

    @Serializable
    private data class RecoveryPayload(
        val formatVersion: Int = FORMAT_VERSION,
        val threshold: Int = THRESHOLD,
        val keyId: String,
        val questions: List<EncryptedShare>
    )

    @Serializable
    private data class EncryptedShare(
        val index: Int,
        val prompt: String,
        val salt: String,
        val nonce: String,
        val ciphertext: String
    )

    fun supports(manifest: BackupKeyManifest): Boolean =
        manifest.recoveryNonce == MANIFEST_MARKER

    fun create(
        masterKey: ByteArray,
        keyId: String,
        questions: List<BackupRecoveryQuestion>
    ): String {
        require(masterKey.size == SHARE_BYTES - 1) { "The backup master key is invalid." }
        require(questions.size in THRESHOLD..3) { "Set two or three recovery questions." }

        val prompts = questions.map { normalizePrompt(it.prompt) }
        require(prompts.distinctBy { it.lowercase(Locale.ROOT) }.size == prompts.size) {
            "Recovery questions must be different."
        }
        val normalizedAnswers = mutableListOf<CharArray>()
        var shares: List<ByteArray>? = null
        var metadataBytes: ByteArray? = null
        return try {
            questions.forEachIndexed { index, question ->
                val answer = normalizeAnswer(question.answer)
                require(answer.size in MIN_ANSWER_LENGTH..MAX_ANSWER_LENGTH) {
                    "Each recovery answer must be 8 to 128 characters."
                }
                normalizedAnswers += answer
                require(normalizedAnswers.dropLast(1).none { it.contentEquals(answer) }) {
                    "Recovery answers must be different."
                }
                require(question.prompt == prompts[index]) {
                    "Recovery questions cannot be blank."
                }
            }

            val generatedShares = splitSecret(masterKey, questions.size)
            shares = generatedShares
            val entries = questions.mapIndexed { index, question ->
                encryptShare(
                    keyId = keyId,
                    shareIndex = index + 1,
                    prompt = prompts[index],
                    answer = normalizedAnswers[index],
                    share = generatedShares[index]
                )
            }
            val encoded = json.encodeToString(
                RecoveryPayload(keyId = keyId, questions = entries)
            ).toByteArray(Charsets.UTF_8)
            metadataBytes = encoded
            require(encoded.size <= MAX_METADATA_BYTES) { "Recovery question data is too large." }
            Base64.getUrlEncoder().withoutPadding().encodeToString(encoded)
        } finally {
            normalizedAnswers.forEach { it.fill('\u0000') }
            shares?.forEach { it.fill(0) }
            metadataBytes?.fill(0)
        }
    }

    fun questions(manifest: BackupKeyManifest): List<BackupRecoveryPrompt> =
        decode(manifest).questions.map { BackupRecoveryPrompt(it.index, it.prompt) }

    fun unlock(manifest: BackupKeyManifest, answers: Map<Int, CharArray>): ByteArray {
        val payload = decode(manifest)
        val shares = mutableListOf<ByteArray>()
        try {
            payload.questions.forEach { question ->
                val answer = answers[question.index] ?: return@forEach
                val normalized = normalizeAnswer(answer)
                try {
                    if (normalized.size !in MIN_ANSWER_LENGTH..MAX_ANSWER_LENGTH) return@forEach
                    try {
                        shares += decryptShare(manifest.keyId, question, normalized)
                    } catch (_: AEADBadTagException) {
                        // A wrong answer fails authentication; another pair may still be correct.
                    }
                } finally {
                    normalized.fill('\u0000')
                }
            }

            if (shares.size < THRESHOLD) {
                throw IllegalArgumentException("Two recovery answers did not match. Check them and try again.")
            }
            for (first in 0 until shares.lastIndex) {
                for (second in first + 1 until shares.size) {
                    return combineShares(shares[first], shares[second])
                }
            }
            throw IllegalArgumentException("Two recovery answers did not match. Check them and try again.")
        } finally {
            answers.values.forEach { it.fill('\u0000') }
            shares.forEach { it.fill(0) }
        }
    }

    private fun decode(manifest: BackupKeyManifest): RecoveryPayload {
        require(supports(manifest)) {
            "This backup does not have question-based recovery. Restore it with its passkey."
        }
        val bytes = try {
            Base64.getUrlDecoder().decode(manifest.recoveryWrappedMasterKey)
        } catch (failure: IllegalArgumentException) {
            throw IOException("The backup recovery data is invalid.", failure)
        }
        try {
            require(bytes.size <= MAX_METADATA_BYTES) { "The backup recovery data is too large." }
            val payload = try {
                json.decodeFromString<RecoveryPayload>(bytes.toString(Charsets.UTF_8))
            } catch (failure: SerializationException) {
                throw IOException("The backup recovery data is invalid.", failure)
            }
            require(payload.formatVersion == FORMAT_VERSION && payload.threshold == THRESHOLD) {
                "This backup recovery version is not supported."
            }
            require(payload.keyId == manifest.keyId && payload.questions.size in THRESHOLD..3) {
                "The backup recovery data does not match this backup."
            }
            require(payload.questions.map { it.index }.distinct().size == payload.questions.size) {
                "The backup contains duplicate recovery questions."
            }
            payload.questions.forEach { question ->
                require(question.index in 1..3 && question.prompt.isNotBlank()) {
                    "The backup contains an invalid recovery question."
                }
                require(decodeBase64(question.salt).size == SALT_BYTES)
                require(decodeBase64(question.nonce).size == NONCE_BYTES)
                require(decodeBase64(question.ciphertext).size == SHARE_BYTES + TAG_BITS / 8)
            }
            return payload
        } finally {
            bytes.fill(0)
        }
    }

    private fun encryptShare(
        keyId: String,
        shareIndex: Int,
        prompt: String,
        answer: CharArray,
        share: ByteArray
    ): EncryptedShare {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val answerKey = deriveAnswerKey(answer, salt)
        var nonce: ByteArray? = null
        var ciphertext: ByteArray? = null
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(answerKey, "AES"))
            nonce = cipher.iv.copyOf()
            cipher.updateAAD(associatedData(keyId, shareIndex, prompt))
            ciphertext = cipher.doFinal(share)
            return EncryptedShare(
                index = shareIndex,
                prompt = prompt,
                salt = encode(salt),
                nonce = encode(nonce),
                ciphertext = encode(ciphertext)
            )
        } finally {
            salt.fill(0)
            answerKey.fill(0)
            nonce?.fill(0)
            ciphertext?.fill(0)
        }
    }

    private fun decryptShare(
        keyId: String,
        question: EncryptedShare,
        answer: CharArray
    ): ByteArray {
        val salt = decodeBase64(question.salt)
        val nonce = decodeBase64(question.nonce)
        val ciphertext = decodeBase64(question.ciphertext)
        val answerKey = deriveAnswerKey(answer, salt)
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(
                Cipher.DECRYPT_MODE,
                SecretKeySpec(answerKey, "AES"),
                GCMParameterSpec(TAG_BITS, nonce)
            )
            cipher.updateAAD(associatedData(keyId, question.index, question.prompt))
            val share = cipher.doFinal(ciphertext)
            require(share.size == SHARE_BYTES && (share[0].toInt() and 0xff) == question.index) {
                share.fill(0)
                "The backup contains an invalid recovery share."
            }
            return share
        } finally {
            salt.fill(0)
            nonce.fill(0)
            ciphertext.fill(0)
            answerKey.fill(0)
        }
    }

    private fun splitSecret(secret: ByteArray, count: Int): List<ByteArray> {
        val coefficients = ByteArray(secret.size).also(random::nextBytes)
        try {
            return (1..count).map { x ->
                ByteArray(SHARE_BYTES).also { share ->
                    share[0] = x.toByte()
                    secret.forEachIndexed { index, value ->
                        share[index + 1] = (value.toInt() xor multiply(coefficients[index].toInt() and 0xff, x)).toByte()
                    }
                }
            }
        } finally {
            coefficients.fill(0)
        }
    }

    private fun combineShares(first: ByteArray, second: ByteArray): ByteArray {
        require(first.size == SHARE_BYTES && second.size == SHARE_BYTES) {
            "The backup recovery shares are invalid."
        }
        val firstX = first[0].toInt() and 0xff
        val secondX = second[0].toInt() and 0xff
        require(firstX in 1..3 && secondX in 1..3 && firstX != secondX) {
            "The backup recovery shares are invalid."
        }
        val denominatorInverse = inverse(firstX xor secondX)
        val firstWeight = multiply(secondX, denominatorInverse)
        val secondWeight = multiply(firstX, denominatorInverse)
        return ByteArray(SHARE_BYTES - 1) { index ->
            (
                multiply(first[index + 1].toInt() and 0xff, firstWeight) xor
                    multiply(second[index + 1].toInt() and 0xff, secondWeight)
                ).toByte()
        }
    }

    private fun multiply(left: Int, right: Int): Int {
        var a = left
        var b = right
        var result = 0
        while (b != 0) {
            if (b and 1 != 0) result = result xor a
            a = (a shl 1) xor if (a and 0x80 != 0) 0x11b else 0
            b = b ushr 1
        }
        return result and 0xff
    }

    private fun inverse(value: Int): Int {
        require(value != 0) { "The backup recovery shares are invalid." }
        var result = 1
        var base = value
        var exponent = 254
        while (exponent > 0) {
            if (exponent and 1 != 0) result = multiply(result, base)
            base = multiply(base, base)
            exponent = exponent ushr 1
        }
        return result
    }

    private fun deriveAnswerKey(answer: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(answer, salt, PBKDF2_ITERATIONS, 256)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun normalizePrompt(prompt: String): String =
        Normalizer.normalize(prompt, Normalizer.Form.NFKC).trim().also {
            require(it.length in 4..120) { "Each recovery question must be 4 to 120 characters." }
        }

    private fun normalizeAnswer(answer: CharArray): CharArray =
        Normalizer.normalize(String(answer), Normalizer.Form.NFKC)
            .trim()
            .replace(Regex("\\s+"), " ")
            .lowercase(Locale.ROOT)
            .toCharArray()

    private fun associatedData(keyId: String, index: Int, prompt: String): ByteArray =
        "$AAD_PREFIX|$keyId|$index|$prompt".toByteArray(Charsets.UTF_8)

    private fun encode(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun decodeBase64(value: String): ByteArray =
        try {
            Base64.getUrlDecoder().decode(value)
        } catch (failure: IllegalArgumentException) {
            throw IOException("The backup recovery data is invalid.", failure)
        }
}
