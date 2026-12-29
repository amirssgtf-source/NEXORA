package com.gtf.nexora

import android.util.Base64
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Client-side AES-GCM helper for NEXORA message bodies.
 *
 * This is shared-passphrase encryption, not a complete E2EE protocol:
 * identity verification, key agreement, rotation, and recovery are not provided.
 */
object CryptoHelper {
    private const val PREFIX = "NEXORA-ENC:v1:"
    private const val ITERATIONS = 100_000
    private const val KEY_LENGTH = 256
    private const val SALT_LENGTH = 16
    private const val IV_LENGTH = 12
    private const val TAG_LENGTH = 128

    fun isEncrypted(text: String): Boolean = text.trim().startsWith(PREFIX)

    fun encrypt(plainText: String, passphrase: String): String {
        require(passphrase.isNotBlank()) { "عبارت عبور خالی است" }
        val salt = ByteArray(SALT_LENGTH).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_LENGTH).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_LENGTH, iv))
        val cipherText = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return PREFIX + Base64.encodeToString(salt + iv + cipherText, Base64.NO_WRAP)
    }

    fun decrypt(encryptedText: String, passphrase: String): String? {
        if (passphrase.isBlank() || !isEncrypted(encryptedText)) return null
        return try {
            val data = Base64.decode(encryptedText.trim().removePrefix(PREFIX), Base64.NO_WRAP)
            if (data.size < SALT_LENGTH + IV_LENGTH + 16) return null
            val salt = data.copyOfRange(0, SALT_LENGTH)
            val iv = data.copyOfRange(SALT_LENGTH, SALT_LENGTH + IV_LENGTH)
            val cipherText = data.copyOfRange(SALT_LENGTH + IV_LENGTH, data.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(passphrase, salt), GCMParameterSpec(TAG_LENGTH, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, ITERATIONS, KEY_LENGTH)
        return SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
    }
}
