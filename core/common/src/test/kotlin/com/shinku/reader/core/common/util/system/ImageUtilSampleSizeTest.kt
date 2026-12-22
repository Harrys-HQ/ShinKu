package com.shinku.reader.core.common.util.system

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ImageUtilSampleSizeTest {

    @Test
    fun `calculateSampleSize returns 1 when within maxDim or non-positive`() {
        assertEquals(1, calculateSampleSize(1200, 1800, 2048))
        assertEquals(1, calculateSampleSize(2048, 2048, 2048))
        assertEquals(1, calculateSampleSize(0, 1000, 2048))
        assertEquals(1, calculateSampleSize(1000, 1000, 0))
    }

    @Test
    fun `calculateSampleSize scales by powers of two for oversized images`() {
        assertEquals(2, calculateSampleSize(3000, 4000, 2048))
        assertEquals(4, calculateSampleSize(6000, 8000, 2048))
        assertEquals(4, calculateSampleSize(2000, 8000, 2048))
    }
}
