package com.shinku.reader.ui.reader

import android.os.Build
import com.shinku.reader.core.common.util.system.ImageUtil
import com.shinku.reader.data.coil.TachiyomiImageDecoder
import com.shinku.reader.ui.reader.loader.HttpPageLoader
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReaderOptimizationTest {

    @Test
    fun `recognized standard image formats skip cbz cover detection`() {
        var coverChecks = 0
        listOf(
            ImageUtil.ImageType.JPEG,
            ImageUtil.ImageType.PNG,
            ImageUtil.ImageType.WEBP,
            ImageUtil.ImageType.GIF,
        ).forEach { type ->
            val applicable = TachiyomiImageDecoder.Factory.isApplicable(
                type = type,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isCoverImageArchive = {
                    coverChecks++
                    true
                },
            )
            assertFalse(applicable)
        }
        assertEquals(0, coverChecks)
    }

    @Test
    fun `avif and jxl are applicable without checking cbz cover archive`() {
        var coverChecks = 0
        listOf(ImageUtil.ImageType.AVIF, ImageUtil.ImageType.JXL).forEach { type ->
            val applicable = TachiyomiImageDecoder.Factory.isApplicable(
                type = type,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isCoverImageArchive = {
                    coverChecks++
                    false
                },
            )
            assertTrue(applicable)
        }
        assertEquals(0, coverChecks)
    }

    @Test
    fun `heif is applicable only below Android O without checking cbz cover archive`() {
        var coverChecks = 0
        assertTrue(
            TachiyomiImageDecoder.Factory.isApplicable(
                type = ImageUtil.ImageType.HEIF,
                sdkInt = Build.VERSION_CODES.N_MR1,
                isCoverImageArchive = {
                    coverChecks++
                    true
                },
            ),
        )
        assertFalse(
            TachiyomiImageDecoder.Factory.isApplicable(
                type = ImageUtil.ImageType.HEIF,
                sdkInt = Build.VERSION_CODES.O,
                isCoverImageArchive = {
                    coverChecks++
                    true
                },
            ),
        )
        assertEquals(0, coverChecks)
    }

    @Test
    fun `unknown image type delegates to cbz cover archive check`() {
        var coverChecks = 0
        assertTrue(
            TachiyomiImageDecoder.Factory.isApplicable(
                type = null,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isCoverImageArchive = {
                    coverChecks++
                    true
                },
            ),
        )
        assertFalse(
            TachiyomiImageDecoder.Factory.isApplicable(
                type = null,
                sdkInt = Build.VERSION_CODES.UPSIDE_DOWN_CAKE,
                isCoverImageArchive = {
                    coverChecks++
                    false
                },
            ),
        )
        assertEquals(2, coverChecks)
    }

    @Test
    fun `low ram caps base and predictive preload while standard ram preserves scaling`() {
        assertEquals(10, HttpPageLoader.resolveBasePreloadSize(performanceMode = 0, configuredPreloadSize = 10, isLowRamDevice = false))
        assertEquals(4, HttpPageLoader.resolveBasePreloadSize(performanceMode = 0, configuredPreloadSize = 10, isLowRamDevice = true))
        assertEquals(2, HttpPageLoader.resolveBasePreloadSize(performanceMode = 2, configuredPreloadSize = 10, isLowRamDevice = true))

        assertEquals(
            20,
            HttpPageLoader.resolveDynamicPreloadSize(
                basePreloadSize = 10,
                canLoadAhead = true,
                predictiveLoading = true,
                avgPageTimeMs = 2_000L,
                isLowRamDevice = false,
            ),
        )
        assertEquals(
            6,
            HttpPageLoader.resolveDynamicPreloadSize(
                basePreloadSize = 4,
                canLoadAhead = true,
                predictiveLoading = true,
                avgPageTimeMs = 2_000L,
                isLowRamDevice = true,
            ),
        )
        assertEquals(
            4,
            HttpPageLoader.resolveDynamicPreloadSize(
                basePreloadSize = 10,
                canLoadAhead = false,
                predictiveLoading = true,
                avgPageTimeMs = 2_000L,
                isLowRamDevice = false,
            ),
        )
    }
}
