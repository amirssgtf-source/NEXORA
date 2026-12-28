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
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource

/**
 * Android-only client-side encryption.
 * AES-256-GCM encrypts message content; RSA-OAEP wraps the random AES key
 * separately for each conversation participant. Private RSA keys stay in Android Keystore.
 */
object CryptoHelper {
    private const val ALIAS = "nexora_e2ee_rsa_v1"
    private const val PREFIX = "NEXORA-E2EE:v1:"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private val oaep = OAEPParameterSpec("SHA-256", "MGF1", MGF1ParameterSpec.SHA1, PSource.PSpecified.DEFAULT)

    fun isE2ee(value: String): Boolean = value.startsWith(PREFIX)

    @Synchronized
    fun getOrCreatePublicKey(): String {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (!store.containsAlias(ALIAS)) {
            val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_RSA, ANDROID_KEYSTORE)
            generator.initialize(
                KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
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
        cipher.init(Cipher.ENCRYPT_MODE, aes, GCMParameterSpec(128, iv))
        val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val wrapped = JSONObject()
        publicKeys.forEach { (uid, encoded) ->
            val keyFactory = java.security.KeyFactory.getInstance("RSA")
            val publicKey = keyFactory.generatePublic(java.security.spec.X509EncodedKeySpec(Base64.decode(encoded, Base64.NO_WRAP)))
            val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            rsa.init(Cipher.ENCRYPT_MODE, publicKey, oaep)
            wrapped.put(uid, Base64.encodeToString(rsa.doFinal(aes.encoded), Base64.NO_WRAP))
        }
        val envelope = JSONObject()
            .put("iv", Base64.encodeToString(iv, Base64.NO_WRAP))
            .put("ciphertext", Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .put("keys", wrapped)
        return PREFIX + Base64.encodeToString(envelope.toString().toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
    }

    fun decryptForUser(payload: String, uid: String): String? = try {
        if (!isE2ee(payload)) return null
        val envelope = JSONObject(String(Base64.decode(payload.removePrefix(PREFIX), Base64.NO_WRAP), Charsets.UTF_8))
        val wrapped = envelope.getJSONObject("keys").optString(uid)
        if (wrapped.isBlank()) return null
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val privateKey = (store.getKey(ALIAS, null) as? java.security.PrivateKey) ?: return null
        val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsa.init(Cipher.DECRYPT_MODE, privateKey, oaep)
        val aesBytes = rsa.doFinal(Base64.decode(wrapped, Base64.NO_WRAP))
        val aes = javax.crypto.spec.SecretKeySpec(aesBytes, "AES")
        val gcm = Cipher.getInstance("AES/GCM/NoPadding")
        gcm.init(Cipher.DECRYPT_MODE, aes, GCMParameterSpec(128, Base64.decode(envelope.getString("iv"), Base64.NO_WRAP)))
        String(gcm.doFinal(Base64.decode(envelope.getString("ciphertext"), Base64.NO_WRAP)), Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }
}
