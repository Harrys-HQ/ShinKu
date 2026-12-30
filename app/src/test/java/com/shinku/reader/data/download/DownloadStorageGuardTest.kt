package com.shinku.reader.data.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DownloadStorageGuardTest {

    @Test
    fun `checkFreeSpace allows when above reserve`() {
        val result = DownloadStorageGuard.checkFreeSpace(
            availableBytes = DownloadStorageGuard.DEFAULT_RESERVE_BYTES + 1024L,
        )
        assertTrue(result.allowed)
        assertEquals(DownloadStorageGuard.DEFAULT_RESERVE_BYTES, result.reserveBytes)
    }

    @Test
    fun `checkFreeSpace allows when equal to exact reserve`() {
        val result = DownloadStorageGuard.checkFreeSpace(
            availableBytes = DownloadStorageGuard.DEFAULT_RESERVE_BYTES,
        )
        assertTrue(result.allowed)
    }

    @Test
    fun `checkFreeSpace blocks when below reserve`() {
        val result = DownloadStorageGuard.checkFreeSpace(
            availableBytes = DownloadStorageGuard.DEFAULT_RESERVE_BYTES - 1L,
        )
        assertFalse(result.allowed)
    }

    @Test
    fun `checkFreeSpace fails open when availableBytes is null`() {
        val result = DownloadStorageGuard.checkFreeSpace(availableBytes = null)
        assertTrue(result.allowed)
        assertNull(result.availableBytes)
    }
}
