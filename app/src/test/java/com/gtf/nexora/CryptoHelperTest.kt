package com.gtf.nexora

import android.util.Base64
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CryptoHelperTest {

    @Test
    fun encryptedMessageRoundTripsWithTheCorrectPassphrase() {
        val plainText = "پیام آزمایشی NEXORA"
        val encrypted = CryptoHelper.encrypt(plainText, "correct horse battery staple")

        assertTrue(CryptoHelper.isEncrypted(encrypted))
        assertEquals(plainText, CryptoHelper.decrypt(encrypted, "correct horse battery staple"))
    }

    @Test
    fun samePlaintextProducesDifferentCiphertextsBecauseSaltAndIvAreRandom() {
        val first = CryptoHelper.encrypt("same message", "same passphrase")
        val second = CryptoHelper.encrypt("same message", "same passphrase")

        assertFalse(first == second)
        assertEquals("same message", CryptoHelper.decrypt(first, "same passphrase"))
        assertEquals("same message", CryptoHelper.decrypt(second, "same passphrase"))
    }

    @Test
    fun wrongPassphraseDoesNotReturnPlaintext() {
        val encrypted = CryptoHelper.encrypt("private message", "correct passphrase")

        assertNull(CryptoHelper.decrypt(encrypted, "wrong passphrase"))
    }

    @Test
    fun modifiedAuthenticationTagIsRejected() {
        val encrypted = CryptoHelper.encrypt("private message", "correct passphrase")
        val payload = encrypted.removePrefix("NEXORA-ENC:v1:")
        val bytes = Base64.decode(payload, Base64.NO_WRAP)
        bytes[bytes.lastIndex] = (bytes.last().toInt() xor 1).toByte()
        val tampered = "NEXORA-ENC:v1:" + Base64.encodeToString(bytes, Base64.NO_WRAP)

        assertNull(CryptoHelper.decrypt(tampered, "correct passphrase"))
    }

    @Test
    fun malformedOrUnencryptedPayloadsAreRejected() {
        assertNull(CryptoHelper.decrypt("plain text", "passphrase"))
        assertNull(CryptoHelper.decrypt("NEXORA-ENC:v1:AQID", "passphrase"))
        assertNull(CryptoHelper.decrypt("NEXORA-ENC:v1:AAAA", ""))
    }

    @Test
    fun encryptionRejectsBlankPassphrases() {
        assertThrows(IllegalArgumentException::class.java) {
            CryptoHelper.encrypt("message", "   ")
        }
    }
}
