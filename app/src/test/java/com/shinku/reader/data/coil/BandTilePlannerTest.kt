package com.shinku.reader.data.coil

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class BandTilePlannerTest {

    @Test
    fun `plan tiles giant 20000px webtoon strip into bounded bands`() {
        val plan = BandTilePlanner.plan(
            srcWidth = 800,
            srcHeight = 20_000,
            dstWidth = 800,
        )
        assertEquals(1, plan.sampleSize)
        assertTrue(plan.bandHeights.size > 1)
        assertEquals(0, plan.bandHeights.first().first)
        assertEquals(19_999, plan.bandHeights.last().last)
        // Each band <= 4 MB at 800 * 4 = 3200 bytes/row -> <= 1310 rows
        assertTrue(plan.bandHeights.all { (it.last - it.first + 1) * 800L * 4L <= 4L * 1024L * 1024L })
    }

    @Test
    fun `plan increases sampleSize when strip exceeds maxStripWidth or maxPageBytes`() {
        val plan = BandTilePlanner.plan(
            srcWidth = 8192,
            srcHeight = 16_384,
            dstWidth = 1080,
        )
        assertTrue(plan.sampleSize >= 2)
        assertTrue((8192 / plan.sampleSize) <= 4096)
    }
}
