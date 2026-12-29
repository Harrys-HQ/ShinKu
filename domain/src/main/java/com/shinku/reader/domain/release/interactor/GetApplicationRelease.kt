package com.shinku.reader.domain.release.interactor

import com.shinku.reader.core.common.preference.Preference
import com.shinku.reader.core.common.preference.PreferenceStore
import com.shinku.reader.domain.release.model.Release
import com.shinku.reader.domain.release.service.ReleaseService
import java.time.Instant
import java.time.temporal.ChronoUnit

class GetApplicationRelease(
    private val service: ReleaseService,
    private val preferenceStore: PreferenceStore,
) {

    private val lastChecked: Preference<Long> by lazy {
        preferenceStore.getLong(Preference.appStateKey("last_app_check"), 0)
    }

    suspend fun await(arguments: Arguments): Result {
        val now = Instant.now()

        // Limit checks to once every 3 days at most
        val nextCheckTime = Instant.ofEpochMilli(lastChecked.get()).plus(3, ChronoUnit.DAYS)
        if (!arguments.forceCheck && now.isBefore(nextCheckTime)) {
            return Result.NoNewUpdate
        }

        val release = service.latest(arguments.repository)

        lastChecked.set(now.toEpochMilli())

        // Check if latest version is different from current version
        // SY -->
        val isNewVersion = Companion.isNewVersion(
            arguments.isPreview,
            arguments.syDebugVersion,
            arguments.versionName,
            release.version,
        )
        // SY <--
        return when {
            isNewVersion -> Result.NewUpdate(release)
            else -> Result.NoNewUpdate
        }
    }

    // SY -->
    companion object {
        internal fun isNewVersion(
            isPreview: Boolean,
            syDebugVersion: String,
            versionName: String,
            versionTag: String,
        ): Boolean {
            // Removes prefixes like "r" or "v"
            val newVersion = versionTag.trim().removePrefix("v").removePrefix("V").removePrefix("r").removePrefix("R")
            return if (isPreview) {
                val currentInt = syDebugVersion.toIntOrNull()
                val newInt = newVersion.replace("[^\\d]".toRegex(), "").toIntOrNull()
                currentInt != null && newInt != null && newInt > currentInt
            } else {
                val oldVersion = versionName.trim().removePrefix("v").removePrefix("V").removePrefix("r").removePrefix("R")
                val (newBase, newPre) = splitSemver(newVersion)
                val (oldBase, oldPre) = splitSemver(oldVersion)

                val maxLen = maxOf(newBase.size, oldBase.size)
                for (i in 0 until maxLen) {
                    val newPart = newBase.getOrElse(i) { 0 }
                    val oldPart = oldBase.getOrElse(i) { 0 }
                    if (newPart > oldPart) return true
                    if (newPart < oldPart) return false
                }

                when {
                    oldPre != null && newPre == null -> true
                    oldPre == null && newPre != null -> false
                    oldPre != null && newPre != null -> {
                        val oldNum = oldPre.substringAfterLast('.').toIntOrNull()
                        val newNum = newPre.substringAfterLast('.').toIntOrNull()
                        if (oldNum != null && newNum != null && oldPre.substringBeforeLast('.', "") == newPre.substringBeforeLast('.', "")) {
                            newNum > oldNum
                        } else {
                            newPre > oldPre
                        }
                    }
                    else -> false
                }
            }
        }

        private fun splitSemver(version: String): Pair<List<Int>, String?> {
            val dashIdx = version.indexOf('-')
            val baseStr = if (dashIdx >= 0) version.substring(0, dashIdx) else version
            val preStr = if (dashIdx >= 0 && dashIdx + 1 < version.length) version.substring(dashIdx + 1) else null
            val parts = baseStr.split(".").mapNotNull { it.replace("[^\\d]".toRegex(), "").toIntOrNull() }
            return parts to preStr
        }
    }
    // SY <--

    data class Arguments(
        val isPreview: Boolean,
        val commitCount: Int,
        val versionName: String,
        val repository: String,
        // SY -->
        val syDebugVersion: String,
        // SY <--
        val forceCheck: Boolean = false,
    )

    sealed interface Result {
        data class NewUpdate(val release: Release) : Result
        data object NoNewUpdate : Result
        data object OsTooOld : Result
    }
}
