package com.shinku.reader.util.image

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

enum class AiPanelModelState {
    NOT_DOWNLOADED,
    DOWNLOADING,
    READY,
    ERROR,
}

data class AiPanelModelStatus(
    val state: AiPanelModelState,
    val progress: Float = 0f,
    val sizeBytes: Long = 0L,
    val errorMessage: String? = null,
)

class AiPanelModelManager(
    private val baseDir: File,
) {
    constructor(context: Context) : this(context.filesDir)

    private val modelsDir: File
        get() = File(baseDir, "models")

    private val _status = MutableStateFlow(computeInitialStatus())
    val status: StateFlow<AiPanelModelStatus> = _status.asStateFlow()

    fun getModelFile(): File = File(modelsDir, MODEL_FILENAME)

    fun isModelReady(): Boolean {
        val file = getModelFile()
        return file.exists() && file.length() >= MIN_MODEL_BYTES && isValidTfliteHeader(file)
    }

    fun isValidTfliteHeader(file: File): Boolean {
        if (!file.exists() || file.length() < 8L) return false
        return runCatching {
            file.inputStream().use { input ->
                val header = ByteArray(8)
                val read = input.read(header)
                read == 8 &&
                    header[4] == 'T'.code.toByte() &&
                    header[5] == 'F'.code.toByte() &&
                    header[6] == 'L'.code.toByte() &&
                    header[7] == '3'.code.toByte()
            }
        }.getOrDefault(false)
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun verifySha256(file: File, expectedSha256: String): Boolean {
        if (!file.exists() || expectedSha256.isBlank()) return false
        return sha256Hex(file).equals(expectedSha256.trim(), ignoreCase = true)
    }

    fun importModel(
        inputStream: InputStream,
        expectedSha256: String? = null,
    ): Result<File> {
        modelsDir.mkdirs()
        val tmpFile = File(modelsDir, "$MODEL_FILENAME.tmp")
        val targetFile = getModelFile()
        return runCatching {
            inputStream.use { input ->
                tmpFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
            if (!isValidTfliteHeader(tmpFile)) {
                error("Invalid TFLite model header (missing TFL3 identifier)")
            }
            if (!expectedSha256.isNullOrBlank() && !verifySha256(tmpFile, expectedSha256)) {
                error("Model checksum verification failed")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            _status.value = AiPanelModelStatus(
                state = AiPanelModelState.READY,
                progress = 1f,
                sizeBytes = targetFile.length(),
            )
            targetFile
        }.onFailure { err ->
            tmpFile.delete()
            _status.value = AiPanelModelStatus(
                state = if (isModelReady()) AiPanelModelState.READY else AiPanelModelState.ERROR,
                sizeBytes = if (isModelReady()) targetFile.length() else 0L,
                errorMessage = err.message ?: "Failed to import model",
            )
        }
    }

    fun downloadModel(
        client: OkHttpClient,
        url: String = PINNED_MODEL_URL,
        expectedSha256: String = PINNED_MODEL_SHA256,
    ): Result<File> {
        if (url.isBlank()) {
            val msg = "No hosted model URL configured yet. Import a local .tflite model file instead."
            _status.value = AiPanelModelStatus(
                state = if (isModelReady()) AiPanelModelState.READY else AiPanelModelState.ERROR,
                sizeBytes = if (isModelReady()) getModelFile().length() else 0L,
                errorMessage = msg,
            )
            return Result.failure(IllegalStateException(msg))
        }

        modelsDir.mkdirs()
        val tmpFile = File(modelsDir, "$MODEL_FILENAME.tmp")
        val targetFile = getModelFile()
        _status.value = AiPanelModelStatus(state = AiPanelModelState.DOWNLOADING, progress = 0f)

        return runCatching {
            val request = Request.Builder().url(url).build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    error("HTTP ${response.code} downloading model")
                }
                val body = response.body ?: error("Empty response body")
                val totalBytes = body.contentLength()
                var downloaded = 0L
                body.byteStream().use { input ->
                    tmpFile.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloaded += read
                            val progress = if (totalBytes > 0) (downloaded.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
                            _status.value = AiPanelModelStatus(
                                state = AiPanelModelState.DOWNLOADING,
                                progress = progress,
                                sizeBytes = downloaded,
                            )
                        }
                    }
                }
            }

            if (!isValidTfliteHeader(tmpFile)) {
                error("Downloaded file is not a valid TFLite model")
            }
            if (expectedSha256.isNotBlank() && !verifySha256(tmpFile, expectedSha256)) {
                error("Downloaded model failed SHA-256 verification")
            }
            if (targetFile.exists()) targetFile.delete()
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            _status.value = AiPanelModelStatus(
                state = AiPanelModelState.READY,
                progress = 1f,
                sizeBytes = targetFile.length(),
            )
            targetFile
        }.onFailure { err ->
            tmpFile.delete()
            _status.value = AiPanelModelStatus(
                state = if (isModelReady()) AiPanelModelState.READY else AiPanelModelState.ERROR,
                sizeBytes = if (isModelReady()) targetFile.length() else 0L,
                errorMessage = err.message ?: "Model download failed",
            )
        }
    }

    fun deleteModel(): Boolean {
        val file = getModelFile()
        val deleted = !file.exists() || file.delete()
        _status.value = AiPanelModelStatus(state = AiPanelModelState.NOT_DOWNLOADED)
        return deleted
    }

    private fun computeInitialStatus(): AiPanelModelStatus {
        val file = getModelFile()
        return if (file.exists() && file.length() >= MIN_MODEL_BYTES && isValidTfliteHeader(file)) {
            AiPanelModelStatus(state = AiPanelModelState.READY, progress = 1f, sizeBytes = file.length())
        } else {
            AiPanelModelStatus(state = AiPanelModelState.NOT_DOWNLOADED)
        }
    }

    companion object {
        const val MODEL_FILENAME = "panel_detector_v1.tflite"
        const val PINNED_MODEL_URL = ""
        const val PINNED_MODEL_SHA256 = ""
        private const val MIN_MODEL_BYTES = 16L
    }
}
