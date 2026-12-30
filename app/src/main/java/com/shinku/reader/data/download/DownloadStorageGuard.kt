package com.shinku.reader.data.download

import android.content.Context
import android.os.StatFs
import com.hippo.unifile.UniFile
import java.io.File

/**
 * Pre-flight storage reserve check to prevent starting or continuing chapter downloads
 * when free disk space drops below [DEFAULT_RESERVE_BYTES].
 */
object DownloadStorageGuard {

    const val DEFAULT_RESERVE_BYTES: Long = 200L * 1024L * 1024L

    data class StorageCheckResult(
        val allowed: Boolean,
        val availableBytes: Long?,
        val reserveBytes: Long,
    )

    fun checkFreeSpace(
        availableBytes: Long?,
        reserveBytes: Long = DEFAULT_RESERVE_BYTES,
    ): StorageCheckResult {
        if (availableBytes == null) {
            return StorageCheckResult(
                allowed = true,
                availableBytes = null,
                reserveBytes = reserveBytes,
            )
        }
        return StorageCheckResult(
            allowed = availableBytes >= reserveBytes,
            availableBytes = availableBytes,
            reserveBytes = reserveBytes,
        )
    }

    fun checkDownloadDirectory(
        context: Context,
        directory: UniFile?,
        reserveBytes: Long = DEFAULT_RESERVE_BYTES,
    ): StorageCheckResult {
        val targetDir = directory?.filePath?.let(::File) ?: context.filesDir
        val available = runCatching { StatFs(targetDir.absolutePath).availableBytes }.getOrNull()
        return checkFreeSpace(available, reserveBytes)
    }
}
