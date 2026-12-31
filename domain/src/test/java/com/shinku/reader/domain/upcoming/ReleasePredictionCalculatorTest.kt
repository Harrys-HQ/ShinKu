package com.shinku.reader.domain.upcoming

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReleasePredictionCalculatorTest {

    @Test
    fun `predictNextRelease computes weekly cadence and confidence`() {
        val day = 24L * 60L * 60L * 1000L
        val base = 1_700_000_000_000L
        val uploads = listOf(base, base + 7 * day, base + 14 * day, base + 21 * day, base + 28 * day, base + 35 * day)

        val prediction = ReleasePredictionCalculator.predictNextRelease(uploads, nowMs = base + 36 * day)
        assertNotNull(prediction)
        assertEquals(base + 42 * day, prediction!!.predictedEpochMs)
        assertEquals(7.0, prediction.medianIntervalDays, 0.01)
        assertEquals(PredictionConfidence.HIGH, prediction.confidence)
    }

    @Test
    fun `predictNextRelease returns null with insufficient intervals`() {
        val base = 1_700_000_000_000L
        assertNull(ReleasePredictionCalculator.predictNextRelease(listOf(base, base + 100_000L)))
    }
}
