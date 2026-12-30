package com.shinku.reader.domain.track.model

import kotlin.math.roundToInt

data class RatingBucket(
    val score: Int,
    val count: Int,
)

data class RatingDistribution(
    val buckets: List<RatingBucket>,
    val scoredTitleCount: Int,
    val unscoredTitleCount: Int,
    val meanScore: Double,
    val medianScore: Double?,
)

object RatingDistributionCalculator {

    fun calculate(
        normalizedScoresPerTitle: List<Double>,
        totalLibraryTitles: Int,
    ): RatingDistribution {
        val validScores = normalizedScoresPerTitle
            .filter { it.isFinite() && it > 0.0 && it <= 10.0 }
            .sorted()

        val counts = IntArray(10)
        for (score in validScores) {
            val bucketIndex = (score.roundToInt().coerceIn(1, 10)) - 1
            counts[bucketIndex]++
        }

        val buckets = (1..10).map { score ->
            RatingBucket(score = score, count = counts[score - 1])
        }

        val scoredCount = validScores.size
        val unscoredCount = (totalLibraryTitles - scoredCount).coerceAtLeast(0)
        val mean = if (scoredCount == 0) 0.0 else validScores.average()
        val median = when {
            scoredCount == 0 -> null
            scoredCount % 2 == 1 -> validScores[scoredCount / 2]
            else -> (validScores[scoredCount / 2 - 1] + validScores[scoredCount / 2]) / 2.0
        }

        return RatingDistribution(
            buckets = buckets,
            scoredTitleCount = scoredCount,
            unscoredTitleCount = unscoredCount,
            meanScore = mean,
            medianScore = median,
        )
    }
}
