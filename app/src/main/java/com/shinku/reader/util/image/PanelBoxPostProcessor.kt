package com.shinku.reader.util.image

import kotlin.math.max
import kotlin.math.min

data class RawPanelDetection(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val confidence: Float,
)

data class LetterboxTransform(
    val scale: Float,
    val padX: Float,
    val padY: Float,
    val inputSize: Int,
)

object PanelBoxPostProcessor {

    fun computeLetterbox(
        srcWidth: Int,
        srcHeight: Int,
        inputSize: Int = 640,
    ): LetterboxTransform {
        if (srcWidth <= 0 || srcHeight <= 0 || inputSize <= 0) {
            return LetterboxTransform(scale = 1f, padX = 0f, padY = 0f, inputSize = inputSize)
        }
        val scale = min(inputSize.toFloat() / srcWidth.toFloat(), inputSize.toFloat() / srcHeight.toFloat())
        val scaledWidth = srcWidth * scale
        val scaledHeight = srcHeight * scale
        val padX = (inputSize - scaledWidth) / 2f
        val padY = (inputSize - scaledHeight) / 2f
        return LetterboxTransform(
            scale = scale,
            padX = padX,
            padY = padY,
            inputSize = inputSize,
        )
    }

    fun unletterbox(
        detection: RawPanelDetection,
        transform: LetterboxTransform,
        srcWidth: Int,
        srcHeight: Int,
    ): RawPanelDetection {
        val invScale = if (transform.scale > 0f) 1f / transform.scale else 1f
        val left = ((detection.left - transform.padX) * invScale).coerceIn(0f, srcWidth.toFloat())
        val top = ((detection.top - transform.padY) * invScale).coerceIn(0f, srcHeight.toFloat())
        val right = ((detection.right - transform.padX) * invScale).coerceIn(0f, srcWidth.toFloat())
        val bottom = ((detection.bottom - transform.padY) * invScale).coerceIn(0f, srcHeight.toFloat())
        return detection.copy(
            left = min(left, right),
            top = min(top, bottom),
            right = max(left, right),
            bottom = max(top, bottom),
        )
    }

    fun iou(a: RawPanelDetection, b: RawPanelDetection): Float {
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interArea = max(0f, interRight - interLeft) * max(0f, interBottom - interTop)
        if (interArea <= 0f) return 0f
        val areaA = max(0f, a.right - a.left) * max(0f, a.bottom - a.top)
        val areaB = max(0f, b.right - b.left) * max(0f, b.bottom - b.top)
        val union = areaA + areaB - interArea
        return if (union > 0f) interArea / union else 0f
    }

    fun applyNms(
        detections: List<RawPanelDetection>,
        confidenceThreshold: Float = 0.35f,
        iouThreshold: Float = 0.45f,
        maxDetections: Int = 12,
    ): List<RawPanelDetection> {
        val sorted = detections
            .filter { it.confidence >= confidenceThreshold && it.right > it.left && it.bottom > it.top }
            .sortedByDescending { it.confidence }

        val selected = mutableListOf<RawPanelDetection>()
        for (candidate in sorted) {
            if (selected.size >= maxDetections) break
            if (selected.none { iou(it, candidate) > iouThreshold }) {
                selected.add(candidate)
            }
        }
        return selected
    }

    /**
     * Parses YOLO-style `[4 + numClasses, numAnchors]` output channels.
     * Supports both normalized `[0..1]` and pixel `[0..inputSize]` box coordinates.
     */
    fun parseYoloOutput(
        channels: Array<FloatArray>,
        inputSize: Int,
        confidenceThreshold: Float = 0.35f,
    ): List<RawPanelDetection> {
        if (channels.size < 5 || inputSize <= 0) return emptyList()
        val numAnchors = channels[0].size
        if (numAnchors == 0) return emptyList()

        val detections = ArrayList<RawPanelDetection>()
        for (i in 0 until numAnchors) {
            var maxConf = 0f
            for (c in 4 until channels.size) {
                val score = channels[c][i]
                if (score > maxConf) maxConf = score
            }
            if (maxConf < confidenceThreshold) continue

            var cx = channels[0][i]
            var cy = channels[1][i]
            var w = channels[2][i]
            var h = channels[3][i]
            if (w <= 0f || h <= 0f) continue

            if (maxOf(cx, cy, w, h) <= 2f) {
                cx *= inputSize
                cy *= inputSize
                w *= inputSize
                h *= inputSize
            }

            val halfW = w / 2f
            val halfH = h / 2f
            detections.add(
                RawPanelDetection(
                    left = cx - halfW,
                    top = cy - halfH,
                    right = cx + halfW,
                    bottom = cy + halfH,
                    confidence = maxConf,
                ),
            )
        }
        return detections
    }

    internal fun toOrderedPanelBounds(
        detections: List<RawPanelDetection>,
        srcWidth: Int,
        srcHeight: Int,
        isRtl: Boolean,
    ): List<PanelDetector.PanelBounds> {
        val bounds = detections.map {
            PanelDetector.PanelBounds(
                left = it.left,
                top = it.top,
                right = it.right,
                bottom = it.bottom,
            )
        }
        return PanelDetector.refinePanelBounds(
            panels = bounds,
            width = srcWidth.toFloat(),
            height = srcHeight.toFloat(),
            isRtl = isRtl,
        )
    }
}
