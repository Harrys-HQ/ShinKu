package com.shinku.reader.util.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.ByteArrayInputStream
import java.io.File

class AiPanelModelManagerTest {

    private fun fakeTfliteBytes(payload: ByteArray = ByteArray(64) { 0x2A }): ByteArray {
        val bytes = ByteArray(8 + payload.size)
        bytes[4] = 'T'.code.toByte()
        bytes[5] = 'F'.code.toByte()
        bytes[6] = 'L'.code.toByte()
        bytes[7] = '3'.code.toByte()
        payload.copyInto(bytes, destinationOffset = 8)
        return bytes
    }

    @Test
    fun `importModel validates TFL3 header and SHA-256 and deletes cleanly`(@TempDir tempDir: File) {
        val manager = AiPanelModelManager(tempDir)
        assertFalse(manager.isModelReady())
        assertEquals(AiPanelModelState.NOT_DOWNLOADED, manager.status.value.state)

        // Reject invalid header
        val invalidResult = manager.importModel(ByteArrayInputStream("not-tflite-bytes-12345".toByteArray()))
        assertTrue(invalidResult.isFailure)
        assertFalse(manager.isModelReady())

        // Compute SHA-256 of valid fake model
        val validBytes = fakeTfliteBytes()
        val tempCheck = File(tempDir, "check.tflite").apply { writeBytes(validBytes) }
        val expectedHash = manager.sha256Hex(tempCheck)

        // Reject mismatched SHA-256
        val badHashResult = manager.importModel(
            inputStream = ByteArrayInputStream(validBytes),
            expectedSha256 = "0".repeat(64),
        )
        assertTrue(badHashResult.isFailure)
        assertFalse(manager.isModelReady())

        // Accept matching TFL3 + SHA-256
        val okResult = manager.importModel(
            inputStream = ByteArrayInputStream(validBytes),
            expectedSha256 = expectedHash,
        )
        assertTrue(okResult.isSuccess)
        assertTrue(manager.isModelReady())
        assertEquals(AiPanelModelState.READY, manager.status.value.state)

        // Delete resets state
        assertTrue(manager.deleteModel())
        assertFalse(manager.isModelReady())
        assertEquals(AiPanelModelState.NOT_DOWNLOADED, manager.status.value.state)
    }
}
