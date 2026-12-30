package com.shinku.reader.data.sync

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

object SyncPayloadCipher {

    private val MAGIC = byteArrayOf('S'.code.toByte(), 'K'.code.toByte(), 'E'.code.toByte(), '1'.code.toByte())
    private const val SALT_LEN = 16
    private const val IV_LEN = 12
    private const val TAG_BITS = 128
    private const val KEY_BITS = 256
    private const val PBKDF2_ITERATIONS = 120_000
    private val random = SecureRandom()

    fun isEncryptedEnvelope(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC.size + SALT_LEN + IV_LEN + 16) return false
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) return false
        }
        return true
    }

    fun encrypt(plaintext: ByteArray, passphrase: String): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        val salt = ByteArray(SALT_LEN).also(random::nextBytes)
        val iv = ByteArray(IV_LEN).also(random::nextBytes)
        val key = deriveKey(passphrase, salt)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)

        return ByteArray(MAGIC.size + SALT_LEN + IV_LEN + ciphertext.size).apply {
            var offset = 0
            MAGIC.copyInto(this, offset)
            offset += MAGIC.size
            salt.copyInto(this, offset)
            offset += SALT_LEN
            iv.copyInto(this, offset)
            offset += IV_LEN
            ciphertext.copyInto(this, offset)
        }
    }

    fun decrypt(envelope: ByteArray, passphrase: String): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        require(isEncryptedEnvelope(envelope)) { "Invalid encrypted sync envelope" }

        var offset = MAGIC.size
        val salt = envelope.copyOfRange(offset, offset + SALT_LEN)
        offset += SALT_LEN
        val iv = envelope.copyOfRange(offset, offset + IV_LEN)
        offset += IV_LEN
        val ciphertext = envelope.copyOfRange(offset, envelope.size)

        val key = deriveKey(passphrase, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun deriveKey(passphrase: String, salt: ByteArray): SecretKeySpec {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(passphrase.toCharArray(), salt, PBKDF2_ITERATIONS, KEY_BITS)
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }
}
