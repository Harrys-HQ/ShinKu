package com.shinku.reader.domain.reader

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PerMangaReaderSettingsTest {

    @Test
    fun `TriStateOverride resolves global and explicit states`() {
        assertTrue(TriStateOverride.GLOBAL.resolve(true))
        assertFalse(TriStateOverride.GLOBAL.resolve(false))
        assertTrue(TriStateOverride.ON.resolve(false))
        assertFalse(TriStateOverride.OFF.resolve(true))
    }

    @Test
    fun `PerMangaReaderSettings isEmpty detects default vs customized`() {
        assertTrue(PerMangaReaderSettings().isEmpty())
        assertFalse(PerMangaReaderSettings(brightnessOverlay = -20).isEmpty())
        assertFalse(PerMangaReaderSettings(cropBorders = TriStateOverride.ON).isEmpty())
        assertFalse(PerMangaReaderSettings(blueLightFilter = TriStateOverride.OFF).isEmpty())
        assertFalse(PerMangaReaderSettings(upscalingOverride = UpscalingLevel.HIGH).isEmpty())
    }

    @Test
    fun `UpscalingLevel ordering and target sizes are monotonic`() {
        assertEquals(0, UpscalingLevel.OFF.maxTargetPx)
        assertTrue(UpscalingLevel.FAST.maxTargetPx < UpscalingLevel.BALANCED.maxTargetPx)
        assertTrue(UpscalingLevel.BALANCED.maxTargetPx < UpscalingLevel.HIGH.maxTargetPx)
    }
}
