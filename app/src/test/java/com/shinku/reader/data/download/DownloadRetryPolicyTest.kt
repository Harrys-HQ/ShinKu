package com.shinku.reader.data.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DownloadRetryPolicyTest {

    @Test
    fun `shouldRetry respects maxAttempts boundary`() {
        val config = RetryPolicyConfig(maxAttempts = 3)
        assertTrue(DownloadRetryPolicy.shouldRetry(1, config))
        assertTrue(DownloadRetryPolicy.shouldRetry(2, config))
        assertFalse(DownloadRetryPolicy.shouldRetry(3, config))
    }

    @Test
    fun `computeBackoffMs applies exponential growth, cap, and jitter`() {
        val config = RetryPolicyConfig(maxAttempts = 5, baseDelayMs = 2_000L, maxDelayMs = 10_000L)
        assertEquals(2_000L, DownloadRetryPolicy.computeBackoffMs(1, config, jitterFraction = 0.0))
        assertEquals(4_000L, DownloadRetryPolicy.computeBackoffMs(2, config, jitterFraction = 0.0))
        assertEquals(8_000L, DownloadRetryPolicy.computeBackoffMs(3, config, jitterFraction = 0.0))
        assertEquals(10_000L, DownloadRetryPolicy.computeBackoffMs(4, config, jitterFraction = 0.0))

        // Jitter bounds at randomUnit = 0.0 and 1.0 with 20% jitter
        assertEquals(1_600L, DownloadRetryPolicy.computeBackoffMs(1, config, jitterFraction = 0.2, randomUnit = 0.0))
        assertEquals(2_400L, DownloadRetryPolicy.computeBackoffMs(1, config, jitterFraction = 0.2, randomUnit = 1.0))
    }
}
