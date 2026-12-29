package com.shinku.reader.domain.release.model

import android.os.Build

/**
 * Contains information about the latest release.
 */
data class Release(
    val version: String,
    val info: String,
    val releaseLink: String,
    private val assets: List<String>,
) {

    /**
     * Get download link of latest release from the assets.
     * @return download link of latest release.
     */
    fun getDownloadLink(): String = getDownloadLink(Build.SUPPORTED_ABIS)

    fun getDownloadLink(supportedAbis: Array<String>): String {
        val apkAssets = assets.filter { it.endsWith(".apk", ignoreCase = true) }.ifEmpty { assets }
        if (apkAssets.isEmpty()) return releaseLink

        for (abi in supportedAbis) {
            val matched = apkAssets.find {
                it.contains("-$abi-", ignoreCase = true) || it.endsWith("-$abi.apk", ignoreCase = true)
            }
            if (matched != null) return matched
        }

        return apkAssets.find { it.contains("universal", ignoreCase = true) } ?: apkAssets.first()
    }

    /**
     * Assets class containing download url.
     */
    data class Assets(val downloadLink: String)
}
