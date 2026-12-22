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

    @Test
    fun `detectFromPixels detects 2x2 bordered manga panels without slicing through white interiors`() {
        val width = 400
        val height = 600
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val pixels = IntArray(width * height) { white }

        fun drawBorderedPanel(left: Int, top: Int, right: Int, bottom: Int) {
            for (y in top until bottom) {
                for (x in left until right) {
                    val isBorder = x < left + 3 || x >= right - 3 || y < top + 3 || y >= bottom - 3
                    if (isBorder) {
                        pixels[y * width + x] = black
                    }
                }
            }
        }

        // 2x2 panels with 20px gutters and large empty white interiors
        drawBorderedPanel(20, 20, 190, 290)
        drawBorderedPanel(210, 20, 380, 290)
        drawBorderedPanel(20, 310, 190, 580)
        drawBorderedPanel(210, 310, 380, 580)

        val rtl = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(4, rtl.size)
        assertEquals(
            listOf(
                PanelDetector.PanelBounds(210f, 20f, 380f, 290f),
                PanelDetector.PanelBounds(20f, 20f, 190f, 290f),
                PanelDetector.PanelBounds(210f, 310f, 380f, 580f),
                PanelDetector.PanelBounds(20f, 310f, 190f, 580f),
            ),
            rtl,
        )

        val ltr = PanelDetector.detectFromPixels(pixels, width, height, isRtl = false)
        assertEquals(
            listOf(
                PanelDetector.PanelBounds(20f, 20f, 190f, 290f),
                PanelDetector.PanelBounds(210f, 20f, 380f, 290f),
                PanelDetector.PanelBounds(20f, 310f, 190f, 580f),
                PanelDetector.PanelBounds(210f, 310f, 380f, 580f),
            ),
            ltr,
        )
    }

    @Test
    fun `detectFromPixels rejects splits that would create thin horizontal strips`() {
        val width = 400
        val height = 600
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val pixels = IntArray(width * height) { white }

        fun drawBorderedPanel(left: Int, top: Int, right: Int, bottom: Int) {
            for (y in top until bottom) {
                for (x in left until right) {
                    if (x < left + 3 || x >= right - 3 || y < top + 3 || y >= bottom - 3) {
                        pixels[y * width + x] = black
                    }
                }
            }
        }

        // Tiny 25px-tall strip (< 12% of 600 = 72px) above a full panel
        drawBorderedPanel(20, 20, 380, 45)
        drawBorderedPanel(20, 60, 380, 580)

        val panels = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(1, panels.size)
    }

    @Test
    fun `detectFromPixels never skips 2px vertical panel borders on 1080px wide manga page`() {
        val width = 1080
        val height = 1500
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val pixels = IntArray(width * height) { white }

        fun draw2PxBorderedPanel(left: Int, top: Int, right: Int, bottom: Int) {
            for (y in top until bottom) {
                for (x in left until right) {
                    if (x < left + 2 || x >= right - 2 || y < top + 2 || y >= bottom - 2) {
                        pixels[y * width + x] = black
                    }
                }
            }
        }

        // 3 stacked panels separated by 24px gutters with 2px borders and white interiors
        draw2PxBorderedPanel(40, 40, 1040, 480)
        draw2PxBorderedPanel(40, 504, 1040, 960)
        draw2PxBorderedPanel(40, 984, 1040, 1460)

        val panels = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(
            listOf(
                PanelDetector.PanelBounds(40f, 40f, 1040f, 480f),
                PanelDetector.PanelBounds(40f, 504f, 1040f, 960f),
                PanelDetector.PanelBounds(40f, 984f, 1040f, 1460f),
            ),
            panels,
        )
    }
}
