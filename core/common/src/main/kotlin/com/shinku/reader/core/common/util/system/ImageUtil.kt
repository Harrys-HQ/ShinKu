package com.shinku.reader.core.common.util.system

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import androidx.annotation.ColorInt
import androidx.core.graphics.alpha
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.blue
import androidx.core.graphics.createBitmap
import androidx.core.graphics.get
import androidx.core.graphics.green
import androidx.core.graphics.red
import androidx.exifinterface.media.ExifInterface
import com.hippo.unifile.UniFile
import com.shinku.reader.util.system.GLUtil
import logcat.LogPriority
import okio.Buffer
import okio.BufferedSource
import tachiyomi.decoder.Format
import tachiyomi.decoder.ImageDecoder
import java.io.File
import java.io.InputStream
import java.security.SecureRandom
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

object ImageUtil {

    fun isImage(name: String?, openStream: (() -> InputStream)? = null): Boolean {
        if (name == null) return false
        // SY -->
        if (File(name).extension.equals("cbi", ignoreCase = true)) return true
        // SY <--

        val extension = name.substringAfterLast('.')
        return ImageType.entries.any { it.extension == extension } || openStream?.let { findImageType(it) } != null
    }

    fun findImageType(openStream: () -> InputStream): ImageType? {
        return openStream().use { findImageType(it) }
    }

    fun findImageType(stream: InputStream): ImageType? {
        return try {
            when (getImageType(stream)?.format) {
                Format.Avif -> ImageType.AVIF
                Format.Gif -> ImageType.GIF
                Format.Heif -> ImageType.HEIF
                Format.Jpeg -> ImageType.JPEG
                Format.Jxl -> ImageType.JXL
                Format.Png -> ImageType.PNG
                Format.Webp -> ImageType.WEBP
                else -> null
            }
        } catch (e: Exception) {
            null
        }
    }

    fun getExtensionFromMimeType(mime: String?, openStream: () -> InputStream): String {
        val type = mime?.let { ImageType.entries.find { it.mime == mime } } ?: findImageType(openStream)
        return type?.extension ?: "jpg"
    }

    /** AVIF sequences use the avis brand; the native detector currently reports them as static. */
    fun isAnimatedAvif(source: BufferedSource): Boolean = try {
        source.peek().use { header ->
            if (!header.request(16)) return false
            val size = header.readInt().toLong() and 0xffffffffL
            if (header.readUtf8(4) != "ftyp" || size < 16 || size > 4096 || size % 4 != 0L) return false
            if (!header.request(size - 8)) return false
            val majorBrand = header.readUtf8(4)
            header.skip(4) // minor version is not a compatible brand
            majorBrand == "avis" || (16L until size step 4).any { header.readUtf8(4) == "avis" }
        }
    } catch (_: Exception) {
        false
    }

    fun isAnimatedAndSupported(source: BufferedSource): Boolean {
        return try {
            val type = getImageType(source.peek().inputStream()) ?: return false
            // https://coil-kt.github.io/coil/getting_started/#supported-image-formats
            when (type.format) {
                Format.Gif -> true
                // Animated WebP on Android 9+
                Format.Webp -> type.isAnimated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
                // Animated Heif on Android 11+
                Format.Heif -> type.isAnimated && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                else -> false
            }
        } catch (e: Exception) {
            false
        }
    }

    fun sanitizeAvifSequenceStream(stream: InputStream): InputStream {
        val buffered = if (stream.markSupported()) stream else stream.buffered(64)
        buffered.mark(64)
        val header = ByteArray(16)
        val read = buffered.read(header, 0, 16)
        buffered.reset()
        if (read >= 12 &&
            header[4] == 'f'.code.toByte() && header[5] == 't'.code.toByte() &&
            header[6] == 'y'.code.toByte() && header[7] == 'p'.code.toByte() &&
            header[8] == 'a'.code.toByte() && header[9] == 'v'.code.toByte() &&
            header[10] == 'i'.code.toByte() && header[11] == 's'.code.toByte()
        ) {
            val raw = buffered.readBytes()
            val sanitized = sanitizeAvifSequence(raw)
            return sanitized.inputStream()
        }
        return buffered
    }

    fun sanitizeAvifSequence(bytes: ByteArray): ByteArray {
        if (bytes.size < 16) return bytes
        if (bytes[4] != 'f'.code.toByte() || bytes[5] != 't'.code.toByte() ||
            bytes[6] != 'y'.code.toByte() || bytes[7] != 'p'.code.toByte()
        ) {
            return bytes
        }
        if (bytes[8] != 'a'.code.toByte() || bytes[9] != 'v'.code.toByte() ||
            bytes[10] != 'i'.code.toByte() || bytes[11] != 's'.code.toByte()
        ) {
            return bytes
        }

        val output = bytes.clone()
        output[8] = 'a'.code.toByte()
        output[9] = 'v'.code.toByte()
        output[10] = 'i'.code.toByte()
        output[11] = 'f'.code.toByte()

        var offset = 0
        var metaOffset = -1
        var metaSize = 0
        var moovOffset = -1
        var moovSize = 0

        while (offset + 8 <= output.size) {
            val bSize = ((output[offset].toInt() and 0xFF) shl 24) or
                ((output[offset + 1].toInt() and 0xFF) shl 16) or
                ((output[offset + 2].toInt() and 0xFF) shl 8) or
                (output[offset + 3].toInt() and 0xFF)
            val boxSize = when {
                bSize == 1 && offset + 16 <= output.size -> {
                    var s = 0L
                    for (i in 8 until 16) s = (s shl 8) or (output[offset + i].toLong() and 0xFFL)
                    s.coerceAtMost(output.size.toLong() - offset).toInt()
                }
                bSize == 0 -> output.size - offset
                else -> bSize
            }
            if (boxSize < 8 || offset + boxSize > output.size) break

            val tag = String(output, offset + 4, 4, Charsets.ISO_8859_1)
            if (tag == "meta") {
                metaOffset = offset
                metaSize = boxSize
            } else if (tag == "moov") {
                moovOffset = offset
                moovSize = boxSize
            }
            offset += boxSize
        }

        if (moovOffset > 0 && metaOffset >= 0 && moovOffset > metaOffset) {
            val ilocTag = byteArrayOf('i'.code.toByte(), 'l'.code.toByte(), 'o'.code.toByte(), 'c'.code.toByte())
            val ilocPos = indexOf(output, ilocTag, metaOffset, metaOffset + metaSize)
            if (ilocPos != -1 && ilocPos + 12 <= output.size) {
                val ilocBoxStart = ilocPos - 4
                val version = output[ilocBoxStart + 8].toInt() and 0xFF
                val offsetAndLengthSize = output[ilocBoxStart + 12].toInt() and 0xFF
                val offsetSize = (offsetAndLengthSize shr 4) and 0x0F
                val lengthSize = offsetAndLengthSize and 0x0F
                val baseOffsetAndReserved = output[ilocBoxStart + 13].toInt() and 0xFF
                val baseOffsetSize = (baseOffsetAndReserved shr 4) and 0x0F
                val indexSize = if (version in 1..2) (baseOffsetAndReserved and 0x0F) else 0

                var p = ilocBoxStart + 14
                if (version in 1..2) p += 2
                val itemCount = ((output[p].toInt() and 0xFF) shl 8) or (output[p + 1].toInt() and 0xFF)
                p += 2

                for (i in 0 until itemCount) {
                    if (p >= metaOffset + metaSize) break
                    p += if (version in 1..2) 4 else 2
                    if (version in 1..2) p += 2
                    p += 2
                    p += baseOffsetSize
                    val extentCount = ((output[p].toInt() and 0xFF) shl 8) or (output[p + 1].toInt() and 0xFF)
                    p += 2
                    for (j in 0 until extentCount) {
                        if (version in 1..2 && indexSize > 0) p += indexSize
                        if (offsetSize == 4 && p + 4 <= output.size) {
                            val extentOffset = ((output[p].toInt() and 0xFF) shl 24) or
                                ((output[p + 1].toInt() and 0xFF) shl 16) or
                                ((output[p + 2].toInt() and 0xFF) shl 8) or
                                (output[p + 3].toInt() and 0xFF)
                            if (extentOffset >= moovOffset + moovSize) {
                                val newOffset = extentOffset - moovSize
                                output[p] = (newOffset shr 24).toByte()
                                output[p + 1] = (newOffset shr 16).toByte()
                                output[p + 2] = (newOffset shr 8).toByte()
                                output[p + 3] = newOffset.toByte()
                            }
                        }
                        p += offsetSize + lengthSize
                    }
                }
            }
            val result = ByteArray(output.size - moovSize)
            System.arraycopy(output, 0, result, 0, moovOffset)
            System.arraycopy(output, moovOffset + moovSize, result, moovOffset, output.size - (moovOffset + moovSize))
            return result
        }

        return output
    }

    private fun indexOf(src: ByteArray, target: ByteArray, start: Int, end: Int): Int {
        val limit = (end - target.size).coerceAtMost(src.size - target.size)
        for (i in start..limit) {
            var match = true
            for (j in target.indices) {
                if (src[i + j] != target[j]) {
                    match = false
                    break
                }
            }
            if (match) return i
        }
        return -1
    }

    private fun getImageType(stream: InputStream): tachiyomi.decoder.ImageType? {
        val bytes = ByteArray(32)

        val length = if (stream.markSupported()) {
            stream.mark(bytes.size)
            stream.read(bytes, 0, bytes.size).also { stream.reset() }
        } else {
            stream.read(bytes, 0, bytes.size)
        }

        if (length == -1) {
            return null
        }

        return ImageDecoder.findType(bytes)
    }

    enum class ImageType(val mime: String, val extension: String) {
        AVIF("image/avif", "avif"),
        GIF("image/gif", "gif"),
        HEIF("image/heif", "heif"),
        JPEG("image/jpeg", "jpg"),
        JXL("image/jxl", "jxl"),
        PNG("image/png", "png"),
        WEBP("image/webp", "webp"),
    }

    /**
     * Check whether the image is wide (which we consider a double-page spread).
     *
     * @return true if the width is greater than the height
     */
    fun isWideImage(imageSource: BufferedSource): Boolean {
        val options = extractImageOptions(imageSource)
        return options.outWidth > options.outHeight
    }

    private const val TRANSFORM_JPEG_QUALITY = 90

    internal fun calculateSampleSize(srcWidth: Int, srcHeight: Int, maxDim: Int): Int =
        com.shinku.reader.core.common.util.system.calculateSampleSize(srcWidth, srcHeight, maxDim)

    fun defaultTransformMaxDim(): Int = max(getDisplayMaxHeightInPx * 2, 2048)

    fun decodeSampledBitmap(
        imageSource: BufferedSource,
        maxDim: Int = defaultTransformMaxDim(),
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(imageSource.peek().inputStream(), null, bounds)
        val options = BitmapFactory.Options().apply {
            inSampleSize = calculateSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
        }
        return BitmapFactory.decodeStream(imageSource.inputStream(), null, options)
    }

    /**
     * Extract the 'side' part from [BufferedSource] and return it as [BufferedSource].
     */
    fun splitInHalf(imageSource: BufferedSource, side: Side, sidePadding: Int): BufferedSource {
        val imageBitmap = decodeSampledBitmap(imageSource) ?: return imageSource
        var half: Bitmap? = null
        try {
            val height = imageBitmap.height
            val width = imageBitmap.width

            val singlePage = Rect(0, 0, width / 2 + sidePadding, height)

            val halfBitmap = createBitmap(width / 2 + sidePadding, height)
            half = halfBitmap
            val part = when (side) {
                Side.RIGHT -> Rect(width - width / 2, 0, width, height)
                Side.LEFT -> Rect(0, 0, width / 2, height)
            }
            halfBitmap.applyCanvas {
                drawBitmap(imageBitmap, part, singlePage, null)
            }
            val output = Buffer()
            halfBitmap.compress(Bitmap.CompressFormat.JPEG, TRANSFORM_JPEG_QUALITY, output.outputStream())

            return output
        } finally {
            if (half != null && !half.isRecycled) half.recycle()
            if (!imageBitmap.isRecycled) imageBitmap.recycle()
        }
    }

    fun rotateImage(imageSource: BufferedSource, degrees: Float): BufferedSource {
        val imageBitmap = decodeSampledBitmap(imageSource) ?: return imageSource
        var rotated: Bitmap? = null
        try {
            val rotatedBitmap = rotateBitMap(imageBitmap, degrees)
            rotated = rotatedBitmap

            val output = Buffer()
            rotatedBitmap.compress(Bitmap.CompressFormat.JPEG, TRANSFORM_JPEG_QUALITY, output.outputStream())

            return output
        } finally {
            if (rotated != null && rotated !== imageBitmap && !rotated.isRecycled) rotated.recycle()
            if (!imageBitmap.isRecycled) imageBitmap.recycle()
        }
    }

    private fun rotateBitMap(bitmap: Bitmap, degrees: Float): Bitmap {
        val matrix = Matrix().apply { postRotate(degrees) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * Crop a panel rectangle from [bitmap] with optional [paddingFraction] overlap and encode as JPEG.
     * Does not recycle the caller's [bitmap].
     */
    fun cropBitmapRect(
        bitmap: Bitmap,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        paddingFraction: Float = 0.008f,
    ): BufferedSource {
        val padX = if (paddingFraction > 0f) minOf((right - left) * paddingFraction, 6f) else 0f
        val padY = if (paddingFraction > 0f) minOf((bottom - top) * paddingFraction, 6f) else 0f
        val cropLeft = (left - padX).toInt().coerceIn(0, (bitmap.width - 1).coerceAtLeast(0))
        val cropTop = (top - padY).toInt().coerceIn(0, (bitmap.height - 1).coerceAtLeast(0))
        val cropRight = (right + padX).toInt().coerceIn(cropLeft + 1, bitmap.width)
        val cropBottom = (bottom + padY).toInt().coerceIn(cropTop + 1, bitmap.height)
        val cropWidth = (cropRight - cropLeft).coerceAtLeast(1)
        val cropHeight = (cropBottom - cropTop).coerceAtLeast(1)

        var cropped: Bitmap? = null
        try {
            val croppedBitmap = Bitmap.createBitmap(bitmap, cropLeft, cropTop, cropWidth, cropHeight)
            cropped = croppedBitmap
            val output = Buffer()
            croppedBitmap.compress(Bitmap.CompressFormat.JPEG, TRANSFORM_JPEG_QUALITY, output.outputStream())
            return output
        } finally {
            if (cropped != null && cropped !== bitmap && !cropped.isRecycled) {
                cropped.recycle()
            }
        }
    }

    /**
     * Decode [imageSource] and crop the given rectangle with optional [paddingFraction] overlap.
     */
    fun cropRect(
        imageSource: BufferedSource,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        paddingFraction: Float = 0.008f,
    ): BufferedSource {
        val imageBitmap = decodeSampledBitmap(imageSource) ?: return imageSource
        return try {
            cropBitmapRect(imageBitmap, left, top, right, bottom, paddingFraction)
        } finally {
            if (!imageBitmap.isRecycled) imageBitmap.recycle()
        }
    }

    /**
     * Split the image into left and right parts, then merge them into a
     * new vertically-aligned image.
     */
    fun splitAndMerge(imageSource: BufferedSource, upperSide: Side): BufferedSource {
        val imageBitmap = decodeSampledBitmap(imageSource) ?: return imageSource
        var result: Bitmap? = null
        try {
            val height = imageBitmap.height
            val width = imageBitmap.width

            val merged = createBitmap(width / 2, height * 2)
            result = merged
            merged.applyCanvas {
                // right -> upper
                val rightPart = when (upperSide) {
                    Side.RIGHT -> Rect(width - width / 2, 0, width, height)
                    Side.LEFT -> Rect(0, 0, width / 2, height)
                }
                val upperPart = Rect(0, 0, width / 2, height)
                drawBitmap(imageBitmap, rightPart, upperPart, null)
                // left -> bottom
                val leftPart = when (upperSide) {
                    Side.LEFT -> Rect(width - width / 2, 0, width, height)
                    Side.RIGHT -> Rect(0, 0, width / 2, height)
                }
                val bottomPart = Rect(0, height, width / 2, height * 2)
                drawBitmap(imageBitmap, leftPart, bottomPart, null)
            }

            val output = Buffer()
            merged.compress(Bitmap.CompressFormat.JPEG, TRANSFORM_JPEG_QUALITY, output.outputStream())
            return output
        } finally {
            if (result != null && !result.isRecycled) result.recycle()
            if (!imageBitmap.isRecycled) imageBitmap.recycle()
        }
    }

    enum class Side {
        RIGHT,
        LEFT,
    }
    // SY -->

    /**
     * Split the image into left and right parts, then merge them into a
     * new image with added center padding scaled relative to the height of the display view
     * to compensate for scaling.
     */
    fun addHorizontalCenterMargin(
        imageSource: BufferedSource,
        viewHeight: Int,
        backgroundContext: Context,
    ): BufferedSource {
        val imageBitmap = ImageDecoder.newInstance(imageSource.inputStream())?.decode()!!
        var result: Bitmap? = null
        try {
            val height = imageBitmap.height
            val width = imageBitmap.width

            val centerPadding = 96 / (max(1, viewHeight) / height).coerceAtLeast(1)

            val leftSourcePart = Rect(0, 0, width / 2, height)
            val rightSourcePart = Rect(width / 2, 0, width, height)
            val leftTargetPart = Rect(0, 0, width / 2, height)
            val rightTargetPart = Rect(width / 2 + centerPadding, 0, width + centerPadding, height)

            val bgColor = chooseBackground(backgroundContext, imageSource)
            bgColor.setBounds(width / 2, 0, width / 2 + centerPadding, height)
            val padded = createBitmap(width + centerPadding, height)
            result = padded

            padded.applyCanvas {
                drawBitmap(imageBitmap, leftSourcePart, leftTargetPart, null)
                drawBitmap(imageBitmap, rightSourcePart, rightTargetPart, null)
                bgColor.draw(this)
            }

            val output = Buffer()
            padded.compress(Bitmap.CompressFormat.JPEG, TRANSFORM_JPEG_QUALITY, output.outputStream())
            return output
        } finally {
            if (result != null && !result.isRecycled) result.recycle()
            if (!imageBitmap.isRecycled) imageBitmap.recycle()
        }
    }
    // SY <--

    /**
     * Check whether the image is considered a tall image.
     *
     * @return true if the height:width ratio is greater than 3.
     */
    private fun isTallImage(imageSource: BufferedSource): Boolean {
        val options = extractImageOptions(imageSource)

        return (options.outHeight / options.outWidth) > 3
    }

    /**
     * Splits tall images to improve performance of reader
     */
    fun splitTallImage(
        tmpDir: UniFile,
        imageFile: UniFile,
        filenamePrefix: String,
    ): Boolean {
        val imageSource = imageFile.openInputStream().use { Buffer().readFrom(it) }
        if (isAnimatedAndSupported(imageSource) || !isTallImage(imageSource)) {
            return true
        }

        val bitmapRegionDecoder = getBitmapRegionDecoder(imageSource.peek().inputStream())
        if (bitmapRegionDecoder == null) {
            logcat { "Failed to create new instance of BitmapRegionDecoder" }
            return false
        }

        val options = extractImageOptions(imageSource).apply {
            inJustDecodeBounds = false
        }

        val splitDataList = options.splitData

        return try {
            splitDataList.forEach { splitData ->
                val splitImageName = splitImageName(filenamePrefix, splitData.index)
                // Remove pre-existing split if exists (this split shouldn't exist under normal circumstances)
                tmpDir.findFile(splitImageName)?.delete()

                val splitFile = tmpDir.createFile(splitImageName)!!

                val region = Rect(0, splitData.topOffset, splitData.splitWidth, splitData.bottomOffset)

                splitFile.openOutputStream().use { outputStream ->
                    val splitBitmap = bitmapRegionDecoder.decodeRegion(region, options)
                    splitBitmap.compress(Bitmap.CompressFormat.JPEG, 100, outputStream)
                    splitBitmap.recycle()
                }
                logcat {
                    "Success: Split #${splitData.index + 1} with topOffset=${splitData.topOffset} " +
                        "height=${splitData.splitHeight} bottomOffset=${splitData.bottomOffset}"
                }
            }
            imageFile.delete()
            true
        } catch (e: Exception) {
            // Image splits were not successfully saved so delete them and keep the original image
            splitDataList
                .map { splitImageName(filenamePrefix, it.index) }
                .forEach { tmpDir.findFile(it)?.delete() }
            logcat(LogPriority.ERROR, e)
            false
        } finally {
            bitmapRegionDecoder.recycle()
        }
    }

    private fun splitImageName(filenamePrefix: String, index: Int) = "${filenamePrefix}__${"%03d".format(
        Locale.ENGLISH,
        index + 1,
    )}.jpg"

    private val BitmapFactory.Options.splitData
        get(): List<SplitData> {
            val imageHeight = outHeight
            val imageWidth = outWidth

            // -1 so it doesn't try to split when imageHeight = optimalImageHeight
            val partCount = (imageHeight - 1) / optimalImageHeight + 1
            val optimalSplitHeight = imageHeight / partCount

            logcat {
                "Generating SplitData for image (height: $imageHeight): " +
                    "$partCount parts @ ${optimalSplitHeight}px height per part"
            }

            return buildList {
                val range = 0..<partCount
                for (index in range) {
                    // Only continue if the list is empty or there is image remaining
                    if (isNotEmpty() && imageHeight <= last().bottomOffset) break

                    val topOffset = index * optimalSplitHeight
                    var splitHeight = min(optimalSplitHeight, imageHeight - topOffset)

                    if (index == range.last) {
                        val remainingHeight = imageHeight - (topOffset + splitHeight)
                        splitHeight += remainingHeight
                    }

                    add(SplitData(index, topOffset, splitHeight, imageWidth))
                }
            }
        }

    data class SplitData(
        val index: Int,
        val topOffset: Int,
        val splitHeight: Int,
        val splitWidth: Int,
    ) {
        val bottomOffset = topOffset + splitHeight
    }

    fun canUseHardwareBitmap(bitmap: Bitmap): Boolean {
        return canUseHardwareBitmap(bitmap.width, bitmap.height)
    }

    fun canUseHardwareBitmap(imageSource: BufferedSource): Boolean {
        return with(extractImageOptions(imageSource)) {
            canUseHardwareBitmap(outWidth, outHeight)
        }
    }

    var hardwareBitmapThreshold: Int = GLUtil.SAFE_TEXTURE_LIMIT

    private fun canUseHardwareBitmap(width: Int, height: Int): Boolean {
        if (HARDWARE_BITMAP_UNSUPPORTED) return false
        return maxOf(width, height) <= hardwareBitmapThreshold
    }

    /**
     * Determines whether a [Bitmap] is effectively blank (e.g. completely transparent, unrendered,
     * or uniform black) resulting from failed software canvas captures of hardware-accelerated layers.
     */
    fun isBlackOrBlank(bitmap: Bitmap): Boolean {
        if (bitmap.width <= 0 || bitmap.height <= 0) return true
        val stepX = (bitmap.width / 12).coerceAtLeast(1)
        val stepY = (bitmap.height / 12).coerceAtLeast(1)
        var firstColor: Int? = null

        for (x in stepX until bitmap.width step stepX) {
            for (y in stepY until bitmap.height step stepY) {
                val pixel = try {
                    bitmap.getPixel(x, y)
                } catch (_: Throwable) {
                    continue
                }
                val alpha = (pixel ushr 24) and 0xFF
                if (alpha == 0) continue // transparent pixel

                // Check for non-black pixel (allowing slight noise threshold e.g. RGB > 6)
                val r = (pixel ushr 16) and 0xFF
                val g = (pixel ushr 8) and 0xFF
                val b = pixel and 0xFF
                if (r > 6 || g > 6 || b > 6) {
                    if (firstColor == null) {
                        firstColor = pixel
                    } else if (pixel != firstColor) {
                        // Found differing visible pixels with contrast/color: not blank!
                        return false
                    }
                }
            }
        }
        return true
    }

    /**
     * Algorithm for determining what background to accompany a comic/manga page
     */
    fun chooseBackground(context: Context, imageSource: BufferedSource): Drawable {
        val decoder = ImageDecoder.newInstance(imageSource.inputStream())
        val image = decoder?.decode()
        decoder?.recycle()

        val whiteColor = Color.WHITE
        if (image == null) return ColorDrawable(whiteColor)
        if (image.width < 50 || image.height < 50) {
            return ColorDrawable(whiteColor)
        }

        val top = 5
        val bot = image.height - 5
        val left = (image.width * 0.0275).toInt()
        val right = image.width - left
        val midX = image.width / 2
        val midY = image.height / 2
        val offsetX = (image.width * 0.01).toInt()
        val leftOffsetX = left - offsetX
        val rightOffsetX = right + offsetX

        val topLeftPixel = image[left, top]
        val topRightPixel = image[right, top]
        val midLeftPixel = image[left, midY]
        val midRightPixel = image[right, midY]
        val topCenterPixel = image[midX, top]
        val botLeftPixel = image[left, bot]
        val bottomCenterPixel = image[midX, bot]
        val botRightPixel = image[right, bot]

        val topLeftIsDark = topLeftPixel.isDark()
        val topRightIsDark = topRightPixel.isDark()
        val midLeftIsDark = midLeftPixel.isDark()
        val midRightIsDark = midRightPixel.isDark()
        val topMidIsDark = topCenterPixel.isDark()
        val botLeftIsDark = botLeftPixel.isDark()
        val botRightIsDark = botRightPixel.isDark()

        var darkBG =
            (topLeftIsDark && (botLeftIsDark || botRightIsDark || topRightIsDark || midLeftIsDark || topMidIsDark)) ||
                (topRightIsDark && (botRightIsDark || botLeftIsDark || midRightIsDark || topMidIsDark))

        val topAndBotPixels =
            listOf(topLeftPixel, topCenterPixel, topRightPixel, botRightPixel, bottomCenterPixel, botLeftPixel)
        val isNotWhiteAndCloseTo = topAndBotPixels.mapIndexed { index, color ->
            val other = topAndBotPixels[(index + 1) % topAndBotPixels.size]
            !color.isWhite() && color.isCloseTo(other)
        }
        if (isNotWhiteAndCloseTo.all { it }) {
            return ColorDrawable(topLeftPixel)
        }

        val cornerPixels = listOf(topLeftPixel, topRightPixel, botLeftPixel, botRightPixel)
        val numberOfWhiteCorners = cornerPixels.map { cornerPixel -> cornerPixel.isWhite() }
            .filter { it }
            .size
        if (numberOfWhiteCorners > 2) {
            darkBG = false
        }

        var blackColor = when {
            topLeftIsDark -> topLeftPixel
            topRightIsDark -> topRightPixel
            botLeftIsDark -> botLeftPixel
            botRightIsDark -> botRightPixel
            else -> whiteColor
        }

        var overallWhitePixels = 0
        var overallBlackPixels = 0
        var topBlackStreak = 0
        var topWhiteStreak = 0
        var botBlackStreak = 0
        var botWhiteStreak = 0
        outer@ for (x in intArrayOf(left, right, leftOffsetX, rightOffsetX)) {
            var whitePixelsStreak = 0
            var whitePixels = 0
            var blackPixelsStreak = 0
            var blackPixels = 0
            var blackStreak = false
            var whiteStreak = false
            val notOffset = x == left || x == right
            inner@ for ((index, y) in (0..<image.height step image.height / 25).withIndex()) {
                val pixel = image[x, y]
                val pixelOff = image[x + (if (x < image.width / 2) -offsetX else offsetX), y]
                if (pixel.isWhite()) {
                    whitePixelsStreak++
                    whitePixels++
                    if (notOffset) {
                        overallWhitePixels++
                    }
                    if (whitePixelsStreak > 14) {
                        whiteStreak = true
                    }
                    if (whitePixelsStreak > 6 && whitePixelsStreak >= index - 1) {
                        topWhiteStreak = whitePixelsStreak
                    }
                } else {
                    whitePixelsStreak = 0
                    if (pixel.isDark() && pixelOff.isDark()) {
                        blackPixels++
                        if (notOffset) {
                            overallBlackPixels++
                        }
                        blackPixelsStreak++
                        if (blackPixelsStreak >= 14) {
                            blackStreak = true
                        }
                        continue@inner
                    }
                }
                if (blackPixelsStreak > 6 && blackPixelsStreak >= index - 1) {
                    topBlackStreak = blackPixelsStreak
                }
                blackPixelsStreak = 0
            }
            if (blackPixelsStreak > 6) {
                botBlackStreak = blackPixelsStreak
            } else if (whitePixelsStreak > 6) {
                botWhiteStreak = whitePixelsStreak
            }
            when {
                blackPixels > 22 -> {
                    if (x == right || x == rightOffsetX) {
                        blackColor = when {
                            topRightIsDark -> topRightPixel
                            botRightIsDark -> botRightPixel
                            else -> blackColor
                        }
                    }
                    darkBG = true
                    overallWhitePixels = 0
                    break@outer
                }
                blackStreak -> {
                    darkBG = true
                    if (x == right || x == rightOffsetX) {
                        blackColor = when {
                            topRightIsDark -> topRightPixel
                            botRightIsDark -> botRightPixel
                            else -> blackColor
                        }
                    }
                    if (blackPixels > 18) {
                        overallWhitePixels = 0
                        break@outer
                    }
                }
                whiteStreak || whitePixels > 22 -> darkBG = false
            }
        }

        val topIsBlackStreak = topBlackStreak > topWhiteStreak
        val bottomIsBlackStreak = botBlackStreak > botWhiteStreak
        if (overallWhitePixels > 9 && overallWhitePixels > overallBlackPixels) {
            darkBG = false
        }
        if (topIsBlackStreak && bottomIsBlackStreak) {
            darkBG = true
        }

        val isLandscape = context.resources.configuration?.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (isLandscape) {
            return when {
                darkBG -> ColorDrawable(blackColor)
                else -> ColorDrawable(whiteColor)
            }
        }

        val botCornersIsWhite = botLeftPixel.isWhite() && botRightPixel.isWhite()
        val topCornersIsWhite = topLeftPixel.isWhite() && topRightPixel.isWhite()

        val topCornersIsDark = topLeftIsDark && topRightIsDark
        val botCornersIsDark = botLeftIsDark && botRightIsDark

        val topOffsetCornersIsDark = image[leftOffsetX, top].isDark() && image[rightOffsetX, top].isDark()
        val botOffsetCornersIsDark = image[leftOffsetX, bot].isDark() && image[rightOffsetX, bot].isDark()

        val gradient = when {
            darkBG && botCornersIsWhite -> {
                intArrayOf(blackColor, blackColor, whiteColor, whiteColor)
            }
            darkBG && topCornersIsWhite -> {
                intArrayOf(whiteColor, whiteColor, blackColor, blackColor)
            }
            darkBG -> {
                return ColorDrawable(blackColor)
            }
            topIsBlackStreak ||
                (
                    topCornersIsDark &&
                        topOffsetCornersIsDark &&
                        (topMidIsDark || overallBlackPixels > 9)
                    ) -> {
                intArrayOf(blackColor, blackColor, whiteColor, whiteColor)
            }
            bottomIsBlackStreak ||
                (
                    botCornersIsDark &&
                        botOffsetCornersIsDark &&
                        (bottomCenterPixel.isDark() || overallBlackPixels > 9)
                    ) -> {
                intArrayOf(whiteColor, whiteColor, blackColor, blackColor)
            }
            else -> {
                return ColorDrawable(whiteColor)
            }
        }

        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            gradient,
        )
    }

    private fun @receiver:ColorInt Int.isDark(): Boolean =
        red < 40 && blue < 40 && green < 40 && alpha > 200

    private fun @receiver:ColorInt Int.isCloseTo(other: Int): Boolean =
        abs(red - other.red) < 30 && abs(green - other.green) < 30 && abs(blue - other.blue) < 30

    private fun @receiver:ColorInt Int.isWhite(): Boolean =
        red + blue + green > 740

    /**
     * Used to check an image's dimensions without loading it in the memory.
     */
    private fun extractImageOptions(imageSource: BufferedSource): BitmapFactory.Options {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeStream(imageSource.peek().inputStream(), null, options)
        return options
    }

    /**
     * Creates random exif metadata used as padding to make
     * the size of files inside  CBZ archives unique
     */
    fun addPaddingToImageExif(imageFile: File) {
        try {
            val charPool: List<Char> = ('a'..'z') + ('A'..'Z') + ('0'..'9')
            val padding = List(SecureRandom().nextInt(16384) + 16384) { charPool.random() }.joinToString("")
            val exif = ExifInterface(imageFile.absolutePath)
            exif.setAttribute("UserComment", padding)
            exif.saveAttributes()
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e)
        }
    }
    // SY <--

    private fun getBitmapRegionDecoder(imageStream: InputStream): BitmapRegionDecoder? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            BitmapRegionDecoder.newInstance(imageStream)
        } else {
            @Suppress("DEPRECATION")
            BitmapRegionDecoder.newInstance(imageStream, false)
        }
    }

    private val optimalImageHeight = getDisplayMaxHeightInPx * 2

    /**
     * Taken from Coil
     * (https://github.com/coil-kt/coil/blob/1674d3516f061aeacbe749a435b1924f9648fd41/coil-core/src/androidMain/kotlin/coil3/util/hardwareBitmaps.kt)
     * ---
     * Maintains a list of devices with broken/incomplete/unstable hardware bitmap implementations.
     *
     * Model names are retrieved from
     * [Google's official device list](https://support.google.com/googleplay/answer/1727131?hl=en).
     *
     */
    val HARDWARE_BITMAP_UNSUPPORTED = when (Build.VERSION.SDK_INT) {
        26 -> run {
            val model = Build.MODEL ?: return@run false

            // Samsung Galaxy (ALL)
            if (model.removePrefix("SAMSUNG-").startsWith("SM-")) return@run true

            val device = Build.DEVICE ?: return@run false

            return@run device in arrayOf(
                "nora", "nora_8917", "nora_8917_n", // Moto E5
                "james", "rjames_f", "rjames_go", "pettyl", // Moto E5 Play
                "hannah", "ahannah", "rhannah", // Moto E5 Plus

                "ali", "ali_n", // Moto G6
                "aljeter", "aljeter_n", "jeter", // Moto G6 Play
                "evert", "evert_n", "evert_nt", // Moto G6 Plus

                "G3112", "G3116", "G3121", "G3123", "G3125", // Xperia XA1
                "G3412", "G3416", "G3421", "G3423", "G3426", // Xperia XA1 Plus
                "G3212", "G3221", "G3223", "G3226", // Xperia XA1 Ultra

                "BV6800Pro", // BlackView BV6800Pro
                "CatS41", // Cat S41
                "Hi9Pro", // CHUWI Hi9 Pro
                "manning", // Lenovo K8 Note
                "N5702L", // NUU Mobile G3
            )
        }

        27 -> run {
            val device = Build.DEVICE ?: return@run false

            return@run device in arrayOf(
                "mcv1s", // LG Tribute Empire
                "mcv3", // LG K11
                "mcv5a", // LG Q7
                "mcv7a", // LG Stylo 4

                "A30ATMO", // T-Mobile REVVL 2
                "A70AXLTMO", // T-Mobile REVVL 2 PLUS

                "A3A_8_4G_TMO", // Alcatel 9027W
                "Edison_CKT", // Alcatel ONYX
                "EDISON_TF", // Alcatel TCL XL2
                "FERMI_TF", // Alcatel A501DL
                "U50A_ATT", // Alcatel TETRA
                "U50A_PLUS_ATT", // Alcatel 5059R
                "U50A_PLUS_TF", // Alcatel TCL LX
                "U50APLUSTMO", // Alcatel 5059Z
                "U5A_PLUS_4G", // Alcatel 1X

                "RCT6513W87DK5e", // RCA Galileo Pro
                "RCT6873W42BMF9A", // RCA Voyager
                "RCT6A03W13", // RCA 10 Viking
                "RCT6B03W12", // RCA Atlas 10 Pro
                "RCT6B03W13", // RCA Atlas 10 Pro+
                "RCT6T06E13", // RCA Artemis 10

                "A3_Pro", // Umidigi A3 Pro
                "One", // Umidigi One
                "One_Max", // Umidigi One Max
                "One_Pro", // Umidigi One Pro
                "Z2", // Umidigi Z2
                "Z2_PRO", // Umidigi Z2 Pro

                "Armor_3", // Ulefone Armor 3
                "Armor_6", // Ulefone Armor 6

                "Blackview", // Blackview BV6000
                "BV9500", // Blackview BV9500
                "BV9500Pro", // Blackview BV9500Pro

                "A6L-C", // Nuu A6L-C
                "N5002LA", // Nuu A7L
                "N5501LA", // Nuu A5L

                "Power_2_Pro", // Leagoo Power 2 Pro
                "Power_5", // Leagoo Power 5
                "Z9", // Leagoo Z9

                "V0310WW", // Blu VIVO VI+
                "V0330WW", // Blu VIVO XI

                "A3", // BenQ A3
                "ASUS_X018_4", // Asus ZenFone Max Plus M1 (ZB570TL)
                "C210AE", // Wiko Life
                "fireball", // DROID Incredible 4G LTE
                "ILA_X1", // iLA X1
                "Infinix-X605_sprout", // Infinix NOTE 5 Stylus
                "j7maxlte", // Samsung Galaxy J7 Max
                "KING_KONG_3", // Cubot King Kong 3
                "M10500", // Packard Bell M10500
                "S70", // Altice ALTICE S70
                "S80Lite", // Doogee S80Lite
                "SGINO6", // SGiNO 6
                "st18c10bnn", // Barnes and Noble BNTV650
                "TECNO-CA8", // Tecno CAMON X Pro,
                "SHIFT6m", // SHIFT 6m
            )
        }

        else -> false
    }

    // SY -->
    fun mergeBitmaps(
        imageBitmap: Bitmap,
        imageBitmap2: Bitmap,
        isLTR: Boolean,
        centerMargin: Int,
        @ColorInt background: Int = Color.WHITE,
        progressCallback: ((Int) -> Unit)? = null,
    ): BufferedSource {
        val height = imageBitmap.height
        val width = imageBitmap.width
        val height2 = imageBitmap2.height
        val width2 = imageBitmap2.width

        val maxHeight = max(height, height2)

        val result = Bitmap.createBitmap(width + width2 + centerMargin, max(height, height2), Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(result)
            canvas.drawColor(background)
            val upperPart = Rect(
                if (isLTR) 0 else width2 + centerMargin,
                (maxHeight - height) / 2,
                (if (isLTR) 0 else width2 + centerMargin) + width,
                height + (maxHeight - height) / 2,
            )

            canvas.drawBitmap(imageBitmap, imageBitmap.rect, upperPart, null)
            progressCallback?.invoke(98)
            val bottomPart = Rect(
                if (!isLTR) 0 else width + centerMargin,
                (maxHeight - height2) / 2,
                (if (!isLTR) 0 else width + centerMargin) + width2,
                height2 + (maxHeight - height2) / 2,
            )

            canvas.drawBitmap(imageBitmap2, imageBitmap2.rect, bottomPart, null)
            progressCallback?.invoke(99)

            val output = Buffer()
            result.compress(Bitmap.CompressFormat.JPEG, TRANSFORM_JPEG_QUALITY, output.outputStream())
            progressCallback?.invoke(100)
            output
        } finally {
            if (!result.isRecycled) result.recycle()
        }
    }

    private val Bitmap.rect: Rect
        get() = Rect(0, 0, width, height)
    // SY <--
}

val getDisplayMaxHeightInPx: Int
    get() = Resources.getSystem().displayMetrics.let { max(it.heightPixels, it.widthPixels) }

internal fun calculateSampleSize(srcWidth: Int, srcHeight: Int, maxDim: Int): Int {
    if (srcWidth <= 0 || srcHeight <= 0 || maxDim <= 0) return 1
    var sampleSize = 1
    while (srcWidth / sampleSize > maxDim || srcHeight / sampleSize > maxDim) {
        sampleSize *= 2
    }
    return sampleSize
}
