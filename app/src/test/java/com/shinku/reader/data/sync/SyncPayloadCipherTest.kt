package com.shinku.reader.data.sync

import org.junit.jupiter.api.Assertions.assertArrayEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SyncPayloadCipherTest {

    @Test
    fun `encrypt and decrypt round-trip restores plaintext and rejects wrong passphrase`() {
        val plaintext = "shinku-sync-payload-v1".toByteArray(Charsets.UTF_8)
        assertFalse(SyncPayloadCipher.isEncryptedEnvelope(plaintext))

        val envelope = SyncPayloadCipher.encrypt(plaintext, "correct-horse-battery-staple")
        assertTrue(SyncPayloadCipher.isEncryptedEnvelope(envelope))

        val decrypted = SyncPayloadCipher.decrypt(envelope, "correct-horse-battery-staple")
        assertArrayEquals(plaintext, decrypted)

        assertThrows(Exception::class.java) {
            SyncPayloadCipher.decrypt(envelope, "wrong-passphrase")
        }
    }
}
