package com.shinku.reader.domain.upcoming

enum class PredictionConfidence {
    HIGH,
    MEDIUM,
    LOW,
}

data class ReleasePrediction(
    val predictedEpochMs: Long,
    val medianIntervalDays: Double,
    val confidence: PredictionConfidence,
)

object ReleasePredictionCalculator {

    private const val MIN_INTERVAL_MS = 12L * 60L * 60L * 1000L
    private const val DAY_MS = 24.0 * 60.0 * 60.0 * 1000.0

    fun predictNextRelease(
        uploadTimestampsMs: List<Long>,
        nowMs: Long = System.currentTimeMillis(),
    ): ReleasePrediction? {
        val sorted = uploadTimestampsMs.filter { it > 0L }.sorted()
        if (sorted.size < 3) return null

        val intervals = sorted.zipWithNext { a, b -> b - a }
            .filter { it >= MIN_INTERVAL_MS }
            .sorted()

        if (intervals.size < 2) return null

        val medianMs = if (intervals.size % 2 == 1) {
            intervals[intervals.size / 2]
        } else {
            (intervals[intervals.size / 2 - 1] + intervals[intervals.size / 2]) / 2L
        }
        if (medianMs <= 0L) return null

        val confidence = when {
            intervals.size >= 5 -> PredictionConfidence.HIGH
            intervals.size >= 3 -> PredictionConfidence.MEDIUM
            else -> PredictionConfidence.LOW
        }

        var predicted = sorted.last() + medianMs
        var steps = 0
        while (predicted < nowMs && steps < 4) {
            predicted += medianMs
            steps++
        }

        return ReleasePrediction(
            predictedEpochMs = predicted,
            medianIntervalDays = medianMs / DAY_MS,
            confidence = confidence,
        )
    }
}
