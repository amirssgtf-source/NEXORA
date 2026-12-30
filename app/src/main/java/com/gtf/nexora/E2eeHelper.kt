package com.gtf.nexora

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECGenParameterSpec
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Experimental per-device end-to-end message encryption.
 * Private EC keys are encrypted by an Android Keystore AES key and never uploaded.
 * Each recipient device receives a separate ECDH-derived AES-GCM envelope.
 */
object E2eeHelper {
    data class Identity(
        val deviceId: String,
        val publicKey: String,
        val privateKey: java.security.PrivateKey
    )

    private const val PREFS = "nexora_e2ee"
    private const val MASTER_ALIAS = "nexora_e2ee_master_v1"
    private const val VERSION = 1

    @Synchronized
    fun loadOrCreate(context: Context): Identity {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val deviceId = prefs.getString("device_id", null)
        val publicEncoded = prefs.getString("public_key", null)
        val encryptedPrivate = prefs.getString("private_key_enc", null)
        val ivEncoded = prefs.getString("private_key_iv", null)
        if (deviceId != null && publicEncoded != null && encryptedPrivate != null && ivEncoded != null) {
            val privateBytes = decryptPrivate(
                decode(encryptedPrivate),
                decode(ivEncoded)
            )
            val privateKey = KeyFactory.getInstance("EC")
                .generatePrivate(PKCS8EncodedKeySpec(privateBytes))
            return Identity(deviceId, publicEncoded, privateKey)
        }

        val generator = KeyPairGenerator.getInstance("EC")
        generator.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
        val pair = generator.generateKeyPair()
        val id = java.util.UUID.randomUUID().toString()
        val (encrypted, iv) = encryptPrivate(pair.private.encoded)
        val pub = encode(pair.public.encoded)
        check(prefs.edit()
            .putString("device_id", id)
            .putString("public_key", pub)
            .putString("private_key_enc", encode(encrypted))
            .putString("private_key_iv", encode(iv))
            .commit()) { "ذخیره امن کلید دستگاه انجام نشد" }
        return Identity(id, pub, pair.private)
    }

    fun encryptForDevices(
        plainText: String,
        conversationId: String,
        senderUserId: String,
        devices: JSONArray
    ): String {
        require(plainText.isNotEmpty()) { "پیام خالی است" }
        require(devices.length() in 1..200) { "هیچ دستگاه مقصدی برای رمزنگاری ثبت نشده است" }
        val identity = currentIdentity ?: error("هویت دستگاه بارگذاری نشده است")
        val envelopes = JSONObject()
        for (index in 0 until devices.length()) {
            val device = devices.getJSONObject(index)
            val deviceId = device.getString("device_id")
            val publicKey = KeyFactory.getInstance("EC").generatePublic(
                X509EncodedKeySpec(decode(device.getString("public_key")))
            )
            val ephemeralGenerator = KeyPairGenerator.getInstance("EC")
            ephemeralGenerator.initialize(ECGenParameterSpec("secp256r1"), SecureRandom())
            val ephemeral = ephemeralGenerator.generateKeyPair()
            val shared = KeyAgreement.getInstance("ECDH").run {
                init(ephemeral.private)
                doPhase(publicKey, true)
                generateSecret()
            }
            val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
            val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
            val info = "NEXORA-E2EE-v1|$conversationId|$senderUserId|$deviceId".toByteArray(Charsets.UTF_8)
            val key = hkdf(shared, salt, info)
            val aad = "NEXORA-E2EE-v1|$conversationId|$senderUserId|$deviceId".toByteArray(Charsets.UTF_8)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ciphertext = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
            envelopes.put(deviceId, JSONObject()
                .put("ephemeral_public_key", encode(ephemeral.public.encoded))
                .put("salt", encode(salt))
                .put("iv", encode(iv))
                .put("ciphertext", encode(ciphertext)))
        }
        return JSONObject()
            .put("version", VERSION)
            .put("algorithm", "ECDH-P256-HKDF-SHA256+A256GCM")
            .put("envelopes", envelopes)
            .toString()
    }

    @Volatile private var currentIdentity: Identity? = null

    fun setIdentity(identity: Identity) {
        currentIdentity = identity
    }

    fun decryptForThisDevice(
        payload: String,
        conversationId: String,
        senderUserId: String,
        identity: Identity
    ): String? = try {
        val root = JSONObject(payload)
        if (root.optInt("version") != VERSION ||
            root.optString("algorithm") != "ECDH-P256-HKDF-SHA256+A256GCM") return null
        val envelope = root.optJSONObject("envelopes")?.optJSONObject(identity.deviceId) ?: return null
        val ephemeralPublic = KeyFactory.getInstance("EC").generatePublic(
            X509EncodedKeySpec(decode(envelope.getString("ephemeral_public_key")))
        )
        val shared = KeyAgreement.getInstance("ECDH").run {
            init(identity.privateKey)
            doPhase(ephemeralPublic, true)
            generateSecret()
        }
        val deviceId = identity.deviceId
        val salt = decode(envelope.getString("salt"))
        val info = "NEXORA-E2EE-v1|$conversationId|$senderUserId|$deviceId".toByteArray(Charsets.UTF_8)
        val key = hkdf(shared, salt, info)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(128, decode(envelope.getString("iv")))
        )
        cipher.updateAAD(info)
        String(cipher.doFinal(decode(envelope.getString("ciphertext"))), Charsets.UTF_8)
    } catch (_: Exception) {
        null
    }

    fun fingerprint(publicKey: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(decode(publicKey))
        return digest.joinToString("") { "%02X".format(it) }.chunked(4).joinToString(" ")
    }

    private fun masterKey(): javax.crypto.SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(MASTER_ALIAS, null) as? javax.crypto.SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(
            KeyGenParameterSpec.Builder(
                MASTER_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        )
        return generator.generateKey()
    }

    private fun encryptPrivate(bytes: ByteArray): Pair<ByteArray, ByteArray> {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        // Let Android Keystore generate the IV; randomized encryption rejects caller-supplied IVs.
        cipher.init(Cipher.ENCRYPT_MODE, masterKey())
        return Pair(cipher.doFinal(bytes), cipher.iv)
    }

    private fun decryptPrivate(bytes: ByteArray, iv: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, masterKey(), GCMParameterSpec(128, iv))
        return cipher.doFinal(bytes)
    }

    private fun hkdf(inputKey: ByteArray, salt: ByteArray, info: ByteArray): ByteArray {
        val extract = Mac.getInstance("HmacSHA256")
        extract.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = extract.doFinal(inputKey)
        val expand = Mac.getInstance("HmacSHA256")
        expand.init(SecretKeySpec(prk, "HmacSHA256"))
        expand.update(info)
        expand.update(1.toByte())
        return expand.doFinal().copyOf(32)
    }

    private fun encode(bytes: ByteArray): String =
        Base64.encodeToString(bytes, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)

    private fun decode(value: String): ByteArray =
        Base64.decode(value, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
}
