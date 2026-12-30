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

    @Test
    fun `detectFromPixels splits side-by-side panels bridged by a speech bubble`() {
        val width = 800
        val height = 1000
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

        // Two side-by-side panels with a 24px vertical gutter at x = 388..412
        drawBorderedPanel(20, 200, 388, 700)
        drawBorderedPanel(412, 200, 780, 700)
        // Speech bubble outline crossing the lower 25% of the gutter (y = 540..660)
        drawBorderedPanel(330, 540, 470, 660)

        val rtl = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(2, rtl.size)
        assertEquals(412f, rtl[0].left)
        assertEquals(780f, rtl[0].right)
        assertEquals(20f, rtl[1].left)
        assertEquals(388f, rtl[1].right)

        val ltr = PanelDetector.detectFromPixels(pixels, width, height, isRtl = false)
        assertEquals(2, ltr.size)
        assertEquals(20f, ltr[0].left)
        assertEquals(412f, ltr[1].left)
    }

    @Test
    fun `detectFromPixels does not split a single wide enclosed panel with white interior`() {
        val width = 800
        val height = 1000
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val pixels = IntArray(width * height) { white }

        for (y in 200 until 700) {
            for (x in 20 until 780) {
                if (x < 23 || x >= 777 || y < 203 || y >= 697) {
                    pixels[y * width + x] = black
                }
            }
        }

        val panels = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(1, panels.size)
    }

    @Test
    fun `detectFromPixels splits full-bleed gray screentone page with 13 percent bottom 3-panel strip`() {
        // Reproduces #104 (Isekai Yakkyoku Ch. 72): 1080x975 full-bleed top panel with varying gray
        // edge pixels, a 22px white horizontal gutter (y = 821..843), and a 3-panel bottom strip
        // (y = 843..975, ~13.5% of height) separated by 18px white vertical gutters.
        val width = 1080
        val height = 975
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val gray1 = 0xFFB1B1B1.toInt() // (177,177,177)
        val gray2 = 0xFF5B5B5B.toInt() // (91,91,91)
        val gray3 = 0xFF5D5D5D.toInt() // (93,93,93)
        val pixels = IntArray(width * height) { white }

        // Top full-bleed panel (y = 0..821) with varying gray edges
        for (y in 0 until 821) {
            for (x in 0 until width) {
                pixels[y * width + x] = when {
                    x < width / 3 -> gray1
                    x < (width * 2) / 3 -> gray2
                    else -> gray3
                }
            }
        }
        // Bottom border of top panel at y = 818..821
        for (y in 818 until 821) {
            for (x in 0 until width) {
                pixels[y * width + x] = black
            }
        }

        // Bottom 3-panel strip (y = 843..975) with 18px white vertical gutters
        fun drawBottomPanel(left: Int, right: Int) {
            for (y in 843 until height) {
                for (x in left until right) {
                    val isBorder = x < left + 3 || x >= right - 3 || y < 846 || y >= height - 3
                    pixels[y * width + x] = if (isBorder) black else gray1
                }
            }
        }
        drawBottomPanel(0, 348)
        drawBottomPanel(366, 714)
        drawBottomPanel(732, 1080)

        val rtl = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(2, rtl.size)
        assertEquals(0f, rtl[0].top)
        assertEquals(821f, rtl[0].bottom)
        assertEquals(843f, rtl[1].top)
        assertEquals(975f, rtl[1].bottom)

        val ltr = PanelDetector.detectFromPixels(pixels, width, height, isRtl = false)
        assertEquals(2, ltr.size)
        assertEquals(0f, ltr[0].top)
        assertEquals(821f, ltr[0].bottom)
        assertEquals(843f, ltr[1].top)
        assertEquals(975f, ltr[1].bottom)
    }

    @Test
    fun `detectFromPixels splits full-bleed flashback page with black horizontal gutter`() {
        val width = 600
        val height = 900
        val black = 0xFF000000.toInt()
        val gray1 = 0xFF888888.toInt()
        val gray2 = 0xFF666666.toInt()
        val pixels = IntArray(width * height) { black }

        for (y in 0 until 430) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (x % 2 == 0) gray1 else gray2
            }
        }
        for (y in 450 until height) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (x % 2 == 0) gray2 else gray1
            }
        }

        val panels = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(2, panels.size)
        assertEquals(0f, panels[0].top)
        assertEquals(430f, panels[0].bottom)
        assertEquals(450f, panels[1].top)
        assertEquals(900f, panels[1].bottom)
    }

    @Test
    fun `detectFromPixels splits narrow 4-5px vertical gutters and does not split cut-off speech bubble`() {
        // Reproduces #106 (Isekai Yakkyoku Ch. 72 Page 5): 1080x975 full-bleed top panel,
        // 22px white horizontal gutter (y = 821..843), and bottom 3-panel strip (y = 843..975)
        // with 5px (x = 349..354) and 4px (x = 691..695) white vertical gutters, solid 5px top
        // border, NO bottom border (cut off mid-panel), and a wide white speech bubble interior
        // on the right half of the rightmost panel (x = 800..1080).
        val width = 1080
        val height = 975
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val gray1 = 0xFFB1B1B1.toInt()
        val gray2 = 0xFF5B5B5B.toInt()
        val pixels = IntArray(width * height) { white }

        for (y in 0 until 821) {
            for (x in 0 until width) {
                pixels[y * width + x] = if (x < width / 2) gray1 else gray2
            }
        }
        for (y in 818 until 821) {
            for (x in 0 until width) {
                pixels[y * width + x] = black
            }
        }

        // Bottom strip: solid 5px top border (y = 843..847), open bottom edge
        for (y in 843 until height) {
            for (x in 0 until width) {
                if (x in 349 until 354 || x in 691 until 695) continue
                val isTopBorder = y < 848
                val isSideBorder = x < 3 || x == 346 || x == 356 || x == 688 || x == 697 || x >= width - 3
                val isSpeechBubble = x >= 800 && y >= 855
                pixels[y * width + x] = when {
                    isTopBorder || isSideBorder -> black
                    isSpeechBubble -> white
                    else -> gray1
                }
            }
        }

        val rtl = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(2, rtl.size)
        assertEquals(PanelDetector.PanelBounds(0f, 0f, 1080f, 821f), rtl[0])
        assertEquals(PanelDetector.PanelBounds(0f, 843f, 1080f, 975f), rtl[1])

        val ltr = PanelDetector.detectFromPixels(pixels, width, height, isRtl = false)
        assertEquals(2, ltr.size)
        assertEquals(PanelDetector.PanelBounds(0f, 0f, 1080f, 821f), ltr[0])
        assertEquals(PanelDetector.PanelBounds(0f, 843f, 1080f, 975f), ltr[1])
    }

    @Test
    fun `detectFromPixels splits source-sliced horizontal strip Page 6 (1080x689) into 3 vertical panels`() {
        val width = 1080
        val height = 689
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val gray = 0xFF999999.toInt()
        val pixels = IntArray(width * height) { white }

        for (y in 0 until height) {
            for (x in 0 until width) {
                if (x in 349 until 354 || x in 691 until 695) continue
                val isBorder = y >= height - 4 || x < 3 || x == 346 || x == 356 || x == 688 || x == 697 || x >= width - 3
                pixels[y * width + x] = if (isBorder) black else gray
            }
        }

        val rtl = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(3, rtl.size)
        assertEquals(PanelDetector.PanelBounds(695f, 0f, 1080f, 689f), rtl[0])
        assertEquals(PanelDetector.PanelBounds(354f, 0f, 691f, 689f), rtl[1])
        assertEquals(PanelDetector.PanelBounds(0f, 0f, 349f, 689f), rtl[2])

        val ltr = PanelDetector.detectFromPixels(pixels, width, height, isRtl = false)
        assertEquals(3, ltr.size)
        assertEquals(PanelDetector.PanelBounds(0f, 0f, 349f, 689f), ltr[0])
        assertEquals(PanelDetector.PanelBounds(354f, 0f, 691f, 689f), ltr[1])
        assertEquals(PanelDetector.PanelBounds(695f, 0f, 1080f, 689f), ltr[2])
    }

    @Test
    fun `detectFromPixels does not split single wide cut-off panel with unbroken top border and white speech bubble`() {
        val width = 800
        val height = 400
        val white = 0xFFFFFFFF.toInt()
        val black = 0xFF000000.toInt()
        val gray = 0xFF999999.toInt()
        val pixels = IntArray(width * height) { white }

        // Single wide panel from y = 100..400 with solid top border, cut-off open bottom,
        // gray screentone on the left, and a wide pure-white speech bubble on the right.
        for (y in 100 until height) {
            for (x in 20 until 780) {
                val isBorder = y < 105 || x < 24 || x >= 776
                val isBubble = x in 420 until 740 && y >= 130
                pixels[y * width + x] = when {
                    isBorder -> black
                    isBubble -> white
                    else -> gray
                }
            }
        }

        val panels = PanelDetector.detectFromPixels(pixels, width, height, isRtl = true)
        assertEquals(1, panels.size)
    }
}
