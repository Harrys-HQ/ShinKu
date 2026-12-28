package com.shinku.reader.util.image

import android.graphics.Bitmap
import android.graphics.RectF
import kotlin.math.abs

class PanelDetector {

    /**
     * Detects manga panels in the given bitmap.
     * Returns a list of RectF representing panels in reading order.
     */
    fun detect(bitmap: Bitmap, isRtl: Boolean = true): List<RectF> {
        val width = bitmap.width
        val height = bitmap.height
        if (width <= 0 || height <= 0) {
            return listOf(RectF(0f, 0f, width.toFloat(), height.toFloat()))
        }
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        return detectFromPixels(pixels, width, height, isRtl)
            .map { RectF(it.left, it.top, it.right, it.bottom) }
    }

    internal data class PanelBounds(
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
    ) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    private data class ScanContext(
        val pixels: IntArray,
        val width: Int,
        val height: Int,
        val bgColor: Int,
        val minHorizontalGutter: Int,
        val minVerticalGutter: Int,
        val minPanelWidth: Float,
        val minPanelHeight: Float,
    )

    companion object {
        private const val WHITE_COLOR: Int = 0xFFFFFFFF.toInt()
        private const val BLACK_COLOR: Int = 0xFF000000.toInt()
        private const val COLOR_TOLERANCE = 35
        private const val MAX_DEPTH = 12

        internal fun detectFromPixels(
            pixels: IntArray,
            width: Int,
            height: Int,
            isRtl: Boolean = true,
        ): List<PanelBounds> {
            if (width <= 0 || height <= 0 || pixels.size < width * height) {
                return listOf(PanelBounds(0f, 0f, width.toFloat(), height.toFloat()))
            }

            val bgColor = findBackgroundColor(pixels, width, height)
            val ctx = ScanContext(
                pixels = pixels,
                width = width,
                height = height,
                bgColor = bgColor,
                minHorizontalGutter = maxOf(6, (height * 0.006f).toInt()),
                minVerticalGutter = maxOf(6, (width * 0.006f).toInt()),
                minPanelWidth = width * 0.16f,
                minPanelHeight = height * 0.12f,
            )

            val content = findContentBounds(ctx, 0, 0, width, height)
                ?: return listOf(PanelBounds(0f, 0f, width.toFloat(), height.toFloat()))

            if (height < width * 0.8f) {
                return listOf(content)
            }

            val panels = mutableListOf<PanelBounds>()
            splitRecursive(
                ctx = ctx,
                left = content.left,
                top = content.top,
                right = content.right,
                bottom = content.bottom,
                result = panels,
                depth = 0,
            )

            if (panels.size > 12) {
                return listOf(content)
            }

            return refinePanelBounds(panels, width.toFloat(), height.toFloat(), isRtl)
        }

        private fun findBackgroundColor(pixels: IntArray, width: Int, height: Int): Int {
            val samples = mutableListOf<Int>()
            // 4 corners
            samples.add(pixels[0])
            samples.add(pixels[width - 1])
            samples.add(pixels[(height - 1) * width])
            samples.add(pixels[(height - 1) * width + (width - 1)])

            // Evenly spaced points along top & bottom edges
            val xStep = maxOf(1, width / 24)
            for (x in xStep until (width - 1) step xStep) {
                samples.add(pixels[x])
                samples.add(pixels[(height - 1) * width + x])
            }

            // Evenly spaced points along left & right edges
            val yStep = maxOf(1, height / 24)
            for (y in yStep until (height - 1) step yStep) {
                samples.add(pixels[y * width])
                samples.add(pixels[y * width + (width - 1)])
            }

            val nearWhite = samples.count { isColorMatch(it, WHITE_COLOR) }
            if (nearWhite * 2 >= samples.size) return WHITE_COLOR

            val nearBlack = samples.count { isColorMatch(it, BLACK_COLOR) }
            if (nearBlack * 2 >= samples.size) return BLACK_COLOR

            // Check if any single sample has >= 50% of samples matching it (e.g. cream/off-white paper scans)
            // Only accept bright paper or dark flashback tones; mid-gray screentone edges are not gutters.
            val threshold = (samples.size + 1) / 2
            for (candidate in samples.distinct()) {
                if (isPaperOrDarkBackground(candidate) &&
                    samples.count { isColorMatch(it, candidate) } >= threshold
                ) {
                    return candidate
                }
            }

            // Full-bleed page fallback: probe every 4th interior row for clean near-white vs near-black gutters
            val maxNoise = maxOf(3, width / 100)
            var whiteGutterRows = 0
            var blackGutterRows = 0
            for (y in 0 until height step 4) {
                val rowOffset = y * width
                if (isCleanColorRow(pixels, rowOffset, width, WHITE_COLOR, maxNoise)) {
                    whiteGutterRows++
                } else if (isCleanColorRow(pixels, rowOffset, width, BLACK_COLOR, maxNoise)) {
                    blackGutterRows++
                }
            }

            return if (blackGutterRows >= 4 && whiteGutterRows < 4) {
                BLACK_COLOR
            } else {
                WHITE_COLOR
            }
        }

        private fun isPaperOrDarkBackground(color: Int): Boolean {
            val r = (color ushr 16) and 0xFF
            val g = (color ushr 8) and 0xFF
            val b = color and 0xFF
            return (r >= 200 && g >= 200 && b >= 200) || (r <= 50 && g <= 50 && b <= 50)
        }

        private fun isCleanColorRow(
            pixels: IntArray,
            rowOffset: Int,
            width: Int,
            targetColor: Int,
            maxNoise: Int,
        ): Boolean {
            var consecutiveNonMatch = 0
            var totalNonMatch = 0
            for (x in 0 until width) {
                if (!isColorMatch(pixels[rowOffset + x], targetColor)) {
                    consecutiveNonMatch++
                    totalNonMatch++
                    if (consecutiveNonMatch >= 2 || totalNonMatch > maxNoise) return false
                } else {
                    consecutiveNonMatch = 0
                }
            }
            return true
        }

        private fun findContentBounds(
            ctx: ScanContext,
            left: Int,
            top: Int,
            right: Int,
            bottom: Int,
        ): PanelBounds? {
            if (right - left <= 0 || bottom - top <= 0) return null

            var contentTop = top
            while (contentTop < bottom && isRowEmpty(ctx, left, right, contentTop)) {
                contentTop++
            }
            if (contentTop >= bottom) return null

            var contentBottom = bottom - 1
            while (contentBottom > contentTop && isRowEmpty(ctx, left, right, contentBottom)) {
                contentBottom--
            }

            var contentLeft = left
            while (contentLeft < right && isColumnEmpty(ctx, contentTop, contentBottom + 1, contentLeft)) {
                contentLeft++
            }
            if (contentLeft >= right) return null

            var contentRight = right - 1
            while (contentRight > contentLeft && isColumnEmpty(ctx, contentTop, contentBottom + 1, contentRight)) {
                contentRight--
            }

            return PanelBounds(
                left = contentLeft.toFloat(),
                top = contentTop.toFloat(),
                right = (contentRight + 1).toFloat(),
                bottom = (contentBottom + 1).toFloat(),
            )
        }

        private fun splitRecursive(
            ctx: ScanContext,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            result: MutableList<PanelBounds>,
            depth: Int,
        ) {
            if (depth >= MAX_DEPTH) {
                addTrimmedLeaf(ctx, left, top, right, bottom, result)
                return
            }

            val w = right - left
            val h = bottom - top
            if (w < ctx.minPanelWidth || h < ctx.minPanelHeight) return

            val hGutter = findHorizontalGutter(ctx, left, top, right, bottom)
            if (hGutter != null) {
                splitRecursive(ctx, left, top, right, hGutter.first, result, depth + 1)
                splitRecursive(ctx, left, hGutter.second, right, bottom, result, depth + 1)
                return
            }

            val vGutter = findVerticalGutter(ctx, left, top, right, bottom)
            if (vGutter != null) {
                splitRecursive(ctx, left, top, vGutter.first, bottom, result, depth + 1)
                splitRecursive(ctx, vGutter.second, top, right, bottom, result, depth + 1)
                return
            }

            addTrimmedLeaf(ctx, left, top, right, bottom, result)
        }

        private fun addTrimmedLeaf(
            ctx: ScanContext,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
            result: MutableList<PanelBounds>,
        ) {
            val trimmed = findContentBounds(
                ctx = ctx,
                left = left.toInt().coerceIn(0, ctx.width),
                top = top.toInt().coerceIn(0, ctx.height),
                right = right.toInt().coerceIn(0, ctx.width),
                bottom = bottom.toInt().coerceIn(0, ctx.height),
            )
            result.add(trimmed ?: PanelBounds(left, top, right, bottom))
        }

        private fun findHorizontalGutter(
            ctx: ScanContext,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
        ): Pair<Float, Float>? {
            val start = (top + ctx.minPanelHeight).toInt()
            val end = (bottom - ctx.minPanelHeight).toInt()
            if (start >= end) return null

            val leftInt = left.toInt().coerceIn(0, ctx.width)
            val rightInt = right.toInt().coerceIn(0, ctx.width)

            var bestGutter: Pair<Int, Int>? = null
            var maxGutterHeight = 0
            var currentGutterStart = -1

            for (y in start..end) {
                if (isRowEmpty(ctx, leftInt, rightInt, y)) {
                    if (currentGutterStart == -1) currentGutterStart = y
                } else if (currentGutterStart != -1) {
                    val gutterHeight = y - currentGutterStart
                    if (gutterHeight >= ctx.minHorizontalGutter &&
                        gutterHeight > maxGutterHeight &&
                        currentGutterStart - top >= ctx.minPanelHeight &&
                        bottom - y >= ctx.minPanelHeight
                    ) {
                        maxGutterHeight = gutterHeight
                        bestGutter = currentGutterStart to y
                    }
                    currentGutterStart = -1
                }
            }

            if (currentGutterStart != -1) {
                val gutterEnd = end + 1
                val gutterHeight = gutterEnd - currentGutterStart
                if (gutterHeight >= ctx.minHorizontalGutter &&
                    gutterHeight > maxGutterHeight &&
                    currentGutterStart - top >= ctx.minPanelHeight &&
                    bottom - gutterEnd >= ctx.minPanelHeight
                ) {
                    bestGutter = currentGutterStart to gutterEnd
                }
            }

            return bestGutter?.let { it.first.toFloat() to it.second.toFloat() }
        }

        private fun findVerticalGutter(
            ctx: ScanContext,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
        ): Pair<Float, Float>? {
            val start = (left + ctx.minPanelWidth).toInt()
            val end = (right - ctx.minPanelWidth).toInt()
            if (start >= end) return null

            val topInt = top.toInt().coerceIn(0, ctx.height)
            val bottomInt = bottom.toInt().coerceIn(0, ctx.height)

            var bestGutter: Pair<Int, Int>? = null
            var maxGutterWidth = 0
            var currentGutterStart = -1

            for (x in start..end) {
                if (isColumnEmpty(ctx, topInt, bottomInt, x)) {
                    if (currentGutterStart == -1) currentGutterStart = x
                } else if (currentGutterStart != -1) {
                    val gutterWidth = x - currentGutterStart
                    if (gutterWidth >= ctx.minVerticalGutter &&
                        gutterWidth > maxGutterWidth &&
                        currentGutterStart - left >= ctx.minPanelWidth &&
                        right - x >= ctx.minPanelWidth
                    ) {
                        maxGutterWidth = gutterWidth
                        bestGutter = currentGutterStart to x
                    }
                    currentGutterStart = -1
                }
            }

            if (currentGutterStart != -1) {
                val gutterEnd = end + 1
                val gutterWidth = gutterEnd - currentGutterStart
                if (gutterWidth >= ctx.minVerticalGutter &&
                    gutterWidth > maxGutterWidth &&
                    currentGutterStart - left >= ctx.minPanelWidth &&
                    right - gutterEnd >= ctx.minPanelWidth
                ) {
                    bestGutter = currentGutterStart to gutterEnd
                }
            }

            if (bestGutter != null) {
                return bestGutter.first.toFloat() to bestGutter.second.toFloat()
            }

            val regionWidth = right - left
            val regionHeight = bottom - top
            if (regionWidth >= ctx.minPanelWidth * 2 + ctx.minVerticalGutter &&
                regionWidth >= regionHeight * 0.85f
            ) {
                return findBridgedVerticalGutter(ctx, left, top, right, bottom)
            }
            return null
        }

        private fun findBridgedVerticalGutter(
            ctx: ScanContext,
            left: Float,
            top: Float,
            right: Float,
            bottom: Float,
        ): Pair<Float, Float>? {
            val start = (left + ctx.minPanelWidth).toInt()
            val end = (right - ctx.minPanelWidth).toInt()
            if (start >= end) return null

            val topInt = top.toInt().coerceIn(0, ctx.height)
            val bottomInt = bottom.toInt().coerceIn(0, ctx.height)
            val span = bottomInt - topInt
            if (span <= 0) return null

            val edgeBand = maxOf(6, (span * 0.06f).toInt()).coerceAtMost(span)
            val minRunFromEdge = maxOf(edgeBand, (span * 0.40f).toInt())
            val minTotalBg = (span * 0.55f).toInt()

            var bestGutter: Pair<Int, Int>? = null
            var maxGutterWidth = 0
            var currentGutterStart = -1

            for (x in start..end) {
                if (isBridgedGutterColumn(ctx, topInt, bottomInt, x, edgeBand, minRunFromEdge, minTotalBg)) {
                    if (currentGutterStart == -1) currentGutterStart = x
                } else if (currentGutterStart != -1) {
                    val gutterWidth = x - currentGutterStart
                    if (gutterWidth >= ctx.minVerticalGutter &&
                        gutterWidth > maxGutterWidth &&
                        currentGutterStart - left >= ctx.minPanelWidth &&
                        right - x >= ctx.minPanelWidth
                    ) {
                        maxGutterWidth = gutterWidth
                        bestGutter = currentGutterStart to x
                    }
                    currentGutterStart = -1
                }
            }

            if (currentGutterStart != -1) {
                val gutterEnd = end + 1
                val gutterWidth = gutterEnd - currentGutterStart
                if (gutterWidth >= ctx.minVerticalGutter &&
                    gutterWidth > maxGutterWidth &&
                    currentGutterStart - left >= ctx.minPanelWidth &&
                    right - gutterEnd >= ctx.minPanelWidth
                ) {
                    bestGutter = currentGutterStart to gutterEnd
                }
            }

            return bestGutter?.let { it.first.toFloat() to it.second.toFloat() }
        }

        private fun isBridgedGutterColumn(
            ctx: ScanContext,
            top: Int,
            bottom: Int,
            x: Int,
            edgeBand: Int,
            minRunFromEdge: Int,
            minTotalBg: Int,
        ): Boolean {
            if (x !in 0 until ctx.width || bottom <= top) return false

            var topEdgeEmpty = true
            for (y in top until (top + edgeBand)) {
                if (!isColorMatch(ctx.pixels[y * ctx.width + x], ctx.bgColor)) {
                    topEdgeEmpty = false
                    break
                }
            }

            var bottomEdgeEmpty = true
            for (y in (bottom - edgeBand) until bottom) {
                if (!isColorMatch(ctx.pixels[y * ctx.width + x], ctx.bgColor)) {
                    bottomEdgeEmpty = false
                    break
                }
            }

            if (!topEdgeEmpty && !bottomEdgeEmpty) return false

            var totalBg = 0
            for (y in top until bottom) {
                if (isColorMatch(ctx.pixels[y * ctx.width + x], ctx.bgColor)) {
                    totalBg++
                }
            }
            if (totalBg < minTotalBg) return false

            if (topEdgeEmpty) {
                var run = 0
                var noiseUsed = false
                for (y in top until bottom) {
                    if (isColorMatch(ctx.pixels[y * ctx.width + x], ctx.bgColor)) {
                        run++
                    } else if (!noiseUsed) {
                        noiseUsed = true
                        run++
                    } else {
                        break
                    }
                }
                if (run >= minRunFromEdge) return true
            }

            if (bottomEdgeEmpty) {
                var run = 0
                var noiseUsed = false
                for (y in (bottom - 1) downTo top) {
                    if (isColorMatch(ctx.pixels[y * ctx.width + x], ctx.bgColor)) {
                        run++
                    } else if (!noiseUsed) {
                        noiseUsed = true
                        run++
                    } else {
                        break
                    }
                }
                if (run >= minRunFromEdge) return true
            }

            return false
        }

        private fun isRowEmpty(ctx: ScanContext, left: Int, right: Int, y: Int): Boolean {
            if (y !in 0 until ctx.height || right <= left) return true
            val rowOffset = y * ctx.width
            val span = right - left
            val maxNoise = maxOf(3, span / 100)
            var consecutiveNonBg = 0
            var totalNonBg = 0
            for (x in left until right) {
                if (!isColorMatch(ctx.pixels[rowOffset + x], ctx.bgColor)) {
                    consecutiveNonBg++
                    totalNonBg++
                    if (consecutiveNonBg >= 2 || totalNonBg > maxNoise) return false
                } else {
                    consecutiveNonBg = 0
                }
            }
            return true
        }

        private fun isColumnEmpty(ctx: ScanContext, top: Int, bottom: Int, x: Int): Boolean {
            if (x !in 0 until ctx.width || bottom <= top) return true
            val span = bottom - top
            val maxNoise = maxOf(3, span / 100)
            var consecutiveNonBg = 0
            var totalNonBg = 0
            for (y in top until bottom) {
                if (!isColorMatch(ctx.pixels[y * ctx.width + x], ctx.bgColor)) {
                    consecutiveNonBg++
                    totalNonBg++
                    if (consecutiveNonBg >= 2 || totalNonBg > maxNoise) return false
                } else {
                    consecutiveNonBg = 0
                }
            }
            return true
        }

        private fun isColorMatch(c1: Int, c2: Int): Boolean {
            val r = abs(((c1 ushr 16) and 0xFF) - ((c2 ushr 16) and 0xFF))
            val g = abs(((c1 ushr 8) and 0xFF) - ((c2 ushr 8) and 0xFF))
            val b = abs((c1 and 0xFF) - (c2 and 0xFF))
            return r < COLOR_TOLERANCE && g < COLOR_TOLERANCE && b < COLOR_TOLERANCE
        }

        internal fun refinePanelBounds(
            panels: List<PanelBounds>,
            width: Float,
            height: Float,
            isRtl: Boolean,
        ): List<PanelBounds> {
            if (panels.isEmpty()) return listOf(PanelBounds(0f, 0f, width, height))

            // Remove panels that are too small or too thin (likely artifacts)
            val filtered = panels.filter { it.width > width * 0.15f && it.height > height * 0.12f }
            if (filtered.isEmpty()) return listOf(PanelBounds(0f, 0f, width, height))

            // Sort in reading order: cluster rows top-to-bottom, then sort each row RTL or LTR.
            // Clustering avoids non-transitive threshold comparators in TimSort.
            val verticalThreshold = height * 0.05f
            val byTop = filtered.sortedBy { it.top }
            val rows = mutableListOf<MutableList<PanelBounds>>()
            for (panel in byTop) {
                val currentRow = rows.lastOrNull()
                if (currentRow == null || panel.top - currentRow.first().top >= verticalThreshold) {
                    rows.add(mutableListOf(panel))
                } else {
                    currentRow.add(panel)
                }
            }
            return rows.flatMap { row ->
                if (isRtl) row.sortedByDescending { it.right } else row.sortedBy { it.left }
            }
        }
    }
}
