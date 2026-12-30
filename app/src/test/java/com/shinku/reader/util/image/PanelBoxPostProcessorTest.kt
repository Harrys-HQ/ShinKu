package com.shinku.reader.util.image

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PanelBoxPostProcessorTest {

    @Test
    fun `computeLetterbox and unletterbox round-trip preserves original aspect coordinates`() {
        val srcWidth = 1080
        val srcHeight = 1500
        val transform = PanelBoxPostProcessor.computeLetterbox(srcWidth, srcHeight, inputSize = 640)

        // Expected scale = 640 / 1500 = 0.426667, padX = (640 - 460.8) / 2 = 89.6, padY = 0
        val inLetterbox = RawPanelDetection(
            left = transform.padX + 100f * transform.scale,
            top = transform.padY + 200f * transform.scale,
            right = transform.padX + 980f * transform.scale,
            bottom = transform.padY + 1300f * transform.scale,
            confidence = 0.9f,
        )
        val restored = PanelBoxPostProcessor.unletterbox(inLetterbox, transform, srcWidth, srcHeight)
        assertEquals(100f, restored.left, 0.5f)
        assertEquals(200f, restored.top, 0.5f)
        assertEquals(980f, restored.right, 0.5f)
        assertEquals(1300f, restored.bottom, 0.5f)
    }

    @Test
    fun `applyNms suppresses overlapping lower-confidence boxes and filters weak detections`() {
        val high = RawPanelDetection(100f, 100f, 400f, 500f, confidence = 0.92f)
        val overlapping = RawPanelDetection(110f, 105f, 395f, 495f, confidence = 0.78f)
        val separate = RawPanelDetection(450f, 100f, 800f, 500f, confidence = 0.85f)
        val weak = RawPanelDetection(100f, 600f, 400f, 900f, confidence = 0.20f)

        val result = PanelBoxPostProcessor.applyNms(
            detections = listOf(overlapping, weak, separate, high),
            confidenceThreshold = 0.35f,
            iouThreshold = 0.45f,
        )
        assertEquals(listOf(high, separate), result)
    }

    @Test
    fun `parseYoloOutput handles normalized and pixel coordinates`() {
        val normalized = arrayOf(
            floatArrayOf(0.5f, 0.25f), // cx
            floatArrayOf(0.5f, 0.25f), // cy
            floatArrayOf(0.4f, 0.2f),  // w
            floatArrayOf(0.6f, 0.2f),  // h
            floatArrayOf(0.8f, 0.1f),  // conf
        )
        val normDetections = PanelBoxPostProcessor.parseYoloOutput(normalized, inputSize = 640, confidenceThreshold = 0.35f)
        assertEquals(1, normDetections.size)
        assertEquals(192f, normDetections[0].left, 0.5f)
        assertEquals(128f, normDetections[0].top, 0.5f)
        assertEquals(448f, normDetections[0].right, 0.5f)
        assertEquals(512f, normDetections[0].bottom, 0.5f)

        val pixels = arrayOf(
            floatArrayOf(320f),
            floatArrayOf(320f),
            floatArrayOf(256f),
            floatArrayOf(384f),
            floatArrayOf(0.75f),
        )
        val pxDetections = PanelBoxPostProcessor.parseYoloOutput(pixels, inputSize = 640, confidenceThreshold = 0.35f)
        assertEquals(1, pxDetections.size)
        assertEquals(192f, pxDetections[0].left, 0.5f)
        assertEquals(448f, pxDetections[0].right, 0.5f)
    }

    @Test
    fun `toOrderedPanelBounds sorts detections in RTL and LTR reading order`() {
        val left = RawPanelDetection(50f, 100f, 450f, 600f, 0.9f)
        val right = RawPanelDetection(550f, 105f, 950f, 600f, 0.88f)

        val rtl = PanelBoxPostProcessor.toOrderedPanelBounds(listOf(left, right), 1000, 1400, isRtl = true)
        assertEquals(2, rtl.size)
        assertTrue(rtl[0].left > rtl[1].left)

        val ltr = PanelBoxPostProcessor.toOrderedPanelBounds(listOf(left, right), 1000, 1400, isRtl = false)
        assertEquals(2, ltr.size)
        assertTrue(ltr[0].left < ltr[1].left)
    }
}
