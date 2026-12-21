package com.shinku.reader.util.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PanelDetectorTest {

    @Test
    fun `refinePanelBounds sorts top-to-bottom and respects RTL vs LTR reading order`() {
        val topLeft = PanelDetector.PanelBounds(0f, 0f, 450f, 600f)
        val topRight = PanelDetector.PanelBounds(500f, 10f, 980f, 600f)
        val bottomLeft = PanelDetector.PanelBounds(0f, 650f, 450f, 1300f)
        val bottomRight = PanelDetector.PanelBounds(500f, 655f, 980f, 1300f)
        val input = listOf(bottomLeft, topLeft, bottomRight, topRight)

        val rtl = PanelDetector.refinePanelBounds(input, width = 1000f, height = 1400f, isRtl = true)
        assertEquals(listOf(topRight, topLeft, bottomRight, bottomLeft), rtl)

        val ltr = PanelDetector.refinePanelBounds(input, width = 1000f, height = 1400f, isRtl = false)
        assertEquals(listOf(topLeft, topRight, bottomLeft, bottomRight), ltr)
    }

    @Test
    fun `refinePanelBounds filters small artifacts and falls back to full page when empty`() {
        val artifactNarrow = PanelDetector.PanelBounds(0f, 0f, 50f, 500f) // <= 10% width
        val artifactShort = PanelDetector.PanelBounds(0f, 0f, 500f, 40f) // <= 5% height
        val valid = PanelDetector.PanelBounds(100f, 100f, 900f, 1200f)

        val filtered = PanelDetector.refinePanelBounds(
            panels = listOf(artifactNarrow, artifactShort, valid),
            width = 1000f,
            height = 1400f,
            isRtl = true,
        )
        assertEquals(listOf(valid), filtered)

        val fallback = PanelDetector.refinePanelBounds(
            panels = listOf(artifactNarrow, artifactShort),
            width = 1000f,
            height = 1400f,
            isRtl = true,
        )
        assertEquals(listOf(PanelDetector.PanelBounds(0f, 0f, 1000f, 1400f)), fallback)
    }

    @Test
    fun `refinePanelBounds handles staggered overlapping vertical thresholds without comparator errors`() {
        val staggered = (0 until 20).map { i ->
            val top = i * 42f // 3% of 1400f (< 5% threshold between adjacent panels)
            val left = if (i % 2 == 0) 500f else 0f
            PanelDetector.PanelBounds(left, top, left + 400f, top + 200f)
        }.reversed()

        val rtl = PanelDetector.refinePanelBounds(staggered, width = 1000f, height = 1400f, isRtl = true)
        val ltr = PanelDetector.refinePanelBounds(staggered, width = 1000f, height = 1400f, isRtl = false)

        assertEquals(20, rtl.size)
        assertEquals(20, ltr.size)
    }
}
