package com.shinku.reader.util.image

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.RectF
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OnDevicePanelDetector(
    private val modelManager: AiPanelModelManager,
) {
    private var interpreter: Interpreter? = null
    private var loadedModifiedAt: Long = -1L

    @Synchronized
    private fun getOrCreateInterpreter(): Interpreter? {
        if (!modelManager.isModelReady()) {
            close()
            return null
        }
        val file = modelManager.getModelFile()
        val modifiedAt = file.lastModified()
        val current = interpreter
        if (current != null && loadedModifiedAt == modifiedAt) {
            return current
        }
        current?.close()
        return runCatching {
            val options = Interpreter.Options().apply {
                setNumThreads(2)
            }
            Interpreter(file, options).also {
                interpreter = it
                loadedModifiedAt = modifiedAt
            }
        }.getOrNull()
    }

    @Synchronized
    fun detect(bitmap: Bitmap, isRtl: Boolean = true): List<RectF>? {
        if (bitmap.width <= 0 || bitmap.height <= 0) return null
        val tflite = getOrCreateInterpreter() ?: return null

        return runCatching {
            val inputTensor = tflite.getInputTensor(0)
            val inputShape = inputTensor.shape()
            val inputHeight = inputShape.getOrNull(1)?.takeIf { it > 0 } ?: 640
            val inputWidth = inputShape.getOrNull(2)?.takeIf { it > 0 } ?: 640
            val inputSize = minOf(inputHeight, inputWidth)
            val dataType = inputTensor.dataType()

            val transform = PanelBoxPostProcessor.computeLetterbox(
                srcWidth = bitmap.width,
                srcHeight = bitmap.height,
                inputSize = inputSize,
            )

            val letterboxed = Bitmap.createBitmap(inputSize, inputSize, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(letterboxed)
                canvas.drawColor(Color.WHITE)
                val dest = RectF(
                    transform.padX,
                    transform.padY,
                    transform.padX + bitmap.width * transform.scale,
                    transform.padY + bitmap.height * transform.scale,
                )
                canvas.drawBitmap(bitmap, null, dest, null)

                val inputBuffer = bitmapToInputBuffer(letterboxed, inputSize, dataType)
                val outputTensor = tflite.getOutputTensor(0)
                val outShape = outputTensor.shape()
                if (outShape.size != 3) return null

                val dim1 = outShape[1]
                val dim2 = outShape[2]
                val output = Array(1) { Array(dim1) { FloatArray(dim2) } }
                tflite.run(inputBuffer, output)

                val channels = if (dim1 < dim2) {
                    output[0]
                } else {
                    // Transpose [numAnchors, channels] -> [channels, numAnchors]
                    Array(dim2) { c -> FloatArray(dim1) { a -> output[0][a][c] } }
                }

                val rawDetections = PanelBoxPostProcessor.parseYoloOutput(
                    channels = channels,
                    inputSize = inputSize,
                )
                val nmsDetections = PanelBoxPostProcessor.applyNms(rawDetections)
                    .map { PanelBoxPostProcessor.unletterbox(it, transform, bitmap.width, bitmap.height) }

                if (nmsDetections.isEmpty()) return null

                PanelBoxPostProcessor.toOrderedPanelBounds(
                    detections = nmsDetections,
                    srcWidth = bitmap.width,
                    srcHeight = bitmap.height,
                    isRtl = isRtl,
                ).map { RectF(it.left, it.top, it.right, it.bottom) }
            } finally {
                if (!letterboxed.isRecycled) letterboxed.recycle()
            }
        }.getOrNull()
    }

    private fun bitmapToInputBuffer(
        bitmap: Bitmap,
        inputSize: Int,
        dataType: DataType,
    ): ByteBuffer {
        val bytesPerChannel = if (dataType == DataType.UINT8) 1 else 4
        val buffer = ByteBuffer.allocateDirect(inputSize * inputSize * 3 * bytesPerChannel)
        buffer.order(ByteOrder.nativeOrder())

        val pixels = IntArray(inputSize * inputSize)
        bitmap.getPixels(pixels, 0, inputSize, 0, 0, inputSize, inputSize)

        if (dataType == DataType.UINT8) {
            for (pixel in pixels) {
                buffer.put(((pixel ushr 16) and 0xFF).toByte())
                buffer.put(((pixel ushr 8) and 0xFF).toByte())
                buffer.put((pixel and 0xFF).toByte())
            }
        } else {
            for (pixel in pixels) {
                buffer.putFloat(((pixel ushr 16) and 0xFF) / 255f)
                buffer.putFloat(((pixel ushr 8) and 0xFF) / 255f)
                buffer.putFloat((pixel and 0xFF) / 255f)
            }
        }
        buffer.rewind()
        return buffer
    }

    @Synchronized
    fun close() {
        runCatching { interpreter?.close() }
        interpreter = null
        loadedModifiedAt = -1L
    }
}
