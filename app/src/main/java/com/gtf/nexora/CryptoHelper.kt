package com.gtf.nexora

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONObject
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.spec.MGF1ParameterSpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

/**
 * Android client-side encryption helpers.
 * New chats use per-device RSA-OAEP wrapped AES-256-GCM keys.
 * Legacy Gmail messages retain the passphrase-based NEXORA-ENC:v1 format.
 */
object CryptoHelper {
    private const val ALIAS = "nexora_e2ee_rsa_v1"
    private const val E2EE_PREFIX = "NEXORA-E2EE:v1:"
    private const val LEGACY_PREFIX = "NEXORA-ENC:v1:"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val LEGACY_ITERATIONS = 100_000
    private const val LEGACY_KEY_LENGTH = 256
    private const val LEGACY_SALT_LENGTH = 16
    private const val LEGACY_IV_LENGTH = 12
    private const val GCM_TAG_LENGTH = 128

    private val oaep = OAEPParameterSpec(
        "SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT
    )

    fun isE2ee(value: String): Boolean = value.startsWith(E2EE_PREFIX)

    /** Backward-compatible detector for passphrase-encrypted Gmail messages. */
    fun isEncrypted(text: String): Boolean = text.trim().startsWith(LEGACY_PREFIX)

    /** Backward-compatible encryption for the legacy Gmail screen. */
    fun encrypt(plainText: String, passphrase: String): String {
        require(passphrase.isNotBlank()) { "عبارت عبور خالی است" }
        val salt = ByteArray(LEGACY_SALT_LENGTH).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(LEGACY_IV_LENGTH).also { SecureRandom().nextBytes(it) }
        val key = deriveLegacyKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        val encrypted = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        return LEGACY_PREFIX + Base64.encodeToString(salt + iv + encrypted, Base64.NO_WRAP)
    }

    /** Returns null for a wrong passphrase, malformed payload, or unsupported data. */
    fun decrypt(encryptedText: String, passphrase: String): String? {
        if (passphrase.isBlank() || !isEncrypted(encryptedText)) return null
        return try {
            val data = Base64.decode(encryptedText.trim().removePrefix(LEGACY_PREFIX), Base64.NO_WRAP)
            if (data.size < LEGACY_SALT_LENGTH + LEGACY_IV_LENGTH + 16) return null
            val salt = data.copyOfRange(0, LEGACY_SALT_LENGTH)
            val iv = data.copyOfRange(LEGACY_SALT_LENGTH, LEGACY_SALT_LENGTH + LEGACY_IV_LENGTH)
            val cipherText = data.copyOfRange(LEGACY_SALT_LENGTH + LEGACY_IV_LENGTH, data.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveLegacyKey(passphrase, salt), GCMParameterSpec(GCM_TAG_LENGTH, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private fun deriveLegacyKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, LEGACY_ITERATIONS, LEGACY_KEY_LENGTH)
        return try {
            SecretKeySpec(factory.generateSecret(spec).encoded, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    @Synchronized
    fun getOrCreatePublicKey(): String {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (!store.containsAlias(ALIAS)) {
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
            generator.initialize(
                KeyGenParameterSpec.Builder(
                    ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setKeySize(3072)
                    .setDigests(KeyProperties.DIGEST_SHA256, KeyProperties.DIGEST_SHA1)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                    .setUserAuthenticationRequired(false)
                    .build()
            )
            generator.generateKeyPair()
        }
        val certificate = store.getCertificate(ALIAS) ?: error("کلید عمومی در دسترس نیست")
        return Base64.encodeToString(certificate.publicKey.encoded, Base64.NO_WRAP)
    }

    fun encryptForUsers(plainText: String, publicKeys: Map<String, String>): String {
        require(publicKeys.isNotEmpty()) { "کلید گیرندگان موجود نیست" }
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aes, GCMParameterSpec(GCM_TAG_LENGTH, iv))
        val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val wrapped = JSONObject()
        publicKeys.forEach { (uid, encoded) ->
            require(uid.isNotBlank() && encoded.isNotBlank()) { "کلید عمومی نامعتبر است" }
            val keyFactory = java.security.KeyFactory.getInstance("RSA")
            val publicKey = keyFactory.generatePublic(
                java.security.spec.X509EncodedKeySpec(Base64.decode(encoded, Base64.NO_WRAP))
            )
            val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            rsa.init(Cipher.ENCRYPT_MODE, publicKey, oaep)
            wrapped.put(uid, Base64.encodeToString(rsa.doFinal(aes.encoded), Base64.NO_WRAP))
        }
        val envelope = JSONObject()
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .put("keys", wrapped)
        return E2EE_PREFIX + Base64.encodeToString(
            envelope.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP
        )
    }

    fun decryptForUser(payload: String, uid: String): String? {
        if (!isE2ee(payload) || uid.isBlank()) return null
        return try {
            val decoded = Base64.decode(payload.removePrefix(E2EE_PREFIX), Base64.NO_WRAP)
            val envelope = JSONObject(String(decoded, Charsets.UTF_8))
            val wrapped = envelope.getJSONObject("keys").optString(uid)
            if (wrapped.isBlank()) return null
            val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val privateKey = store.getKey(ALIAS, null) as? java.security.PrivateKey ?: return null
            val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            rsa.init(Cipher.DECRYPT_MODE, privateKey, oaep)
            val aesBytes = rsa.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
            val aes = SecretKeySpec(aesBytes, "AES")
            val gcm = Cipher.getInstance("AES/GCM/NoPadding")
            gcm.init(
                Cipher.DECRYPT_MODE,
                aes,
                GCMParameterSpec(GCM_TAG_LENGTH, Base64.decode(envelope.getString("iv"), Base64.NO_WRAP))
            )
            String(gcm.doFinal(Base64.decode(envelope.getString("ciphertext"), Base64.NO_WRAP)), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }
}
