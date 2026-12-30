package com.shinku.reader.data.download

import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

data class RetryPolicyConfig(
    val maxAttempts: Int = 3,
    val baseDelayMs: Long = 2_000L,
    val maxDelayMs: Long = 30_000L,
)

data class FailedChapterRecord(
    val chapterId: Long,
    val mangaId: Long,
    val mangaTitle: String,
    val chapterName: String,
    val attempts: Int,
    val lastError: String,
    val failedAtMs: Long,
)

object DownloadRetryPolicy {

    fun shouldRetry(attempt: Int, config: RetryPolicyConfig = RetryPolicyConfig()): Boolean {
        return attempt < config.maxAttempts
    }

    fun computeBackoffMs(
        attempt: Int,
        config: RetryPolicyConfig = RetryPolicyConfig(),
        jitterFraction: Double = 0.2,
        randomUnit: Double = Math.random(),
    ): Long {
        if (attempt <= 0) return 0L
        val exp = 2.0.pow((attempt - 1).coerceAtMost(10))
        val rawDelay = min(config.maxDelayMs.toDouble(), config.baseDelayMs * exp)
        val jitterMultiplier = 1.0 + ((randomUnit.coerceIn(0.0, 1.0) * 2.0 - 1.0) * jitterFraction)
        return (rawDelay * jitterMultiplier).roundToLong().coerceAtLeast(0L)
    }
}
