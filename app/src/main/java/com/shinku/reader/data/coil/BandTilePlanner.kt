package com.shinku.reader.data.coil

import kotlin.math.max
import kotlin.math.min

data class BandTilePlan(
    val sampleSize: Int,
    val bandHeights: List<IntRange>,
)

object BandTilePlanner {

    fun plan(
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        stripBytes: Int = 4 * 1024 * 1024,
        maxPageBytes: Int = 128 * 1024 * 1024,
        maxStripWidth: Int = 4096,
    ): BandTilePlan {
        if (srcWidth <= 0 || srcHeight <= 0) {
            return BandTilePlan(sampleSize = 1, bandHeights = emptyList())
        }

        val targetWidth = dstWidth.coerceIn(1, maxStripWidth)
        var sampleSize = 1
        while ((srcWidth / (sampleSize * 2)) >= targetWidth && (srcWidth / sampleSize) > maxStripWidth) {
            sampleSize *= 2
        }
        while ((srcWidth / sampleSize) > maxStripWidth) {
            sampleSize *= 2
        }
        while (((srcWidth.toLong() / sampleSize) * (srcHeight.toLong() / sampleSize) * 4L) > maxPageBytes) {
            sampleSize *= 2
        }

        val decodedWidth = max(1, srcWidth / sampleSize)
        val bytesPerRow = decodedWidth.toLong() * 4L
        val decodedBandRows = max(1, (stripBytes / bytesPerRow).toInt())
        val srcBandRows = max(1, decodedBandRows * sampleSize)

        val bands = ArrayList<IntRange>()
        var top = 0
        while (top < srcHeight) {
            val bottomExclusive = min(top + srcBandRows, srcHeight)
            bands.add(top until bottomExclusive)
            top = bottomExclusive
        }

        return BandTilePlan(
            sampleSize = sampleSize,
            bandHeights = bands,
        )
    }
}
