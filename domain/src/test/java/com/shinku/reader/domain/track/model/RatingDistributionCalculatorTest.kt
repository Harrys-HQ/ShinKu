package com.shinku.reader.domain.track.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class RatingDistributionCalculatorTest {

    @Test
    fun `calculate handles empty scores with unscored count`() {
        val dist = RatingDistributionCalculator.calculate(
            normalizedScoresPerTitle = emptyList(),
            totalLibraryTitles = 12,
        )
        assertEquals(0, dist.scoredTitleCount)
        assertEquals(12, dist.unscoredTitleCount)
        assertEquals(0.0, dist.meanScore)
        assertNull(dist.medianScore)
        assertEquals(10, dist.buckets.size)
        assertEquals(0, dist.buckets.sumOf { it.count })
    }

    @Test
    fun `calculate computes buckets, mean, odd median, and filters invalid scores`() {
        val dist = RatingDistributionCalculator.calculate(
            normalizedScoresPerTitle = listOf(0.0, -1.0, 6.4, 8.0, 9.6, 12.0),
            totalLibraryTitles = 10,
        )
        assertEquals(3, dist.scoredTitleCount)
        assertEquals(7, dist.unscoredTitleCount)
        assertEquals(8.0, dist.meanScore, 1e-6)
        assertEquals(8.0, dist.medianScore!!, 1e-6)
        assertEquals(1, dist.buckets.first { it.score == 6 }.count)
        assertEquals(1, dist.buckets.first { it.score == 8 }.count)
        assertEquals(1, dist.buckets.first { it.score == 10 }.count)
    }

    @Test
    fun `calculate computes even median accurately`() {
        val dist = RatingDistributionCalculator.calculate(
            normalizedScoresPerTitle = listOf(7.0, 9.0),
            totalLibraryTitles = 2,
        )
        assertEquals(8.0, dist.medianScore!!, 1e-6)
        assertEquals(0, dist.unscoredTitleCount)
    }
}
