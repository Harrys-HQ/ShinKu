package com.shinku.reader.domain.reader

import kotlinx.serialization.Serializable

enum class TriStateOverride {
    GLOBAL,
    ON,
    OFF,
    ;

    fun resolve(globalValue: Boolean): Boolean = when (this) {
        GLOBAL -> globalValue
        ON -> true
        OFF -> false
    }
}

enum class UpscalingLevel(val maxTargetPx: Int, val sharpenWeight: Float) {
    OFF(0, 0f),
    FAST(1600, 0.25f),
    BALANCED(2048, 0.50f),
    HIGH(2560, 0.85f),
}

@Serializable
data class PerMangaReaderSettings(
    val brightnessOverlay: Int? = null,
    val zoomStart: Int? = null,
    val blueLightFilter: TriStateOverride = TriStateOverride.GLOBAL,
    val cropBorders: TriStateOverride = TriStateOverride.GLOBAL,
    val upscalingOverride: UpscalingLevel? = null,
) {
    fun isEmpty(): Boolean =
        brightnessOverlay == null &&
            zoomStart == null &&
            blueLightFilter == TriStateOverride.GLOBAL &&
            cropBorders == TriStateOverride.GLOBAL &&
            upscalingOverride == null
}
