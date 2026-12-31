package com.shinku.reader.domain.adaptive

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AdaptivePresetEvaluatorTest {

    @Test
    fun `evaluate triggers presets when context matches and user has not vetoed`() {
        val decision = AdaptivePresetEvaluator.evaluate(
            context = DeviceContextSnapshot(
                hourOfDay = 23,
                isMeteredNetwork = true,
                isPowerSaveMode = false,
                batteryPercent = 15,
            ),
            config = AdaptivePresetConfig(
                nightPresetEnabled = true,
                meteredDataSaverEnabled = true,
                batterySaverCapsEnabled = true,
            ),
        )
        assertTrue(decision.recommendNightFilter)
        assertTrue(decision.enableDataSaver)
        assertEquals(2, decision.preloadPageCap)
    }

    @Test
    fun `evaluate respects user veto over automatic triggers`() {
        val decision = AdaptivePresetEvaluator.evaluate(
            context = DeviceContextSnapshot(
                hourOfDay = 2,
                isMeteredNetwork = true,
                isPowerSaveMode = true,
                batteryPercent = 10,
            ),
            config = AdaptivePresetConfig(
                nightPresetEnabled = true,
                meteredDataSaverEnabled = true,
                batterySaverCapsEnabled = true,
            ),
            userVetoedNight = true,
            userVetoedDataSaver = true,
            userVetoedBatteryCap = true,
        )
        assertFalse(decision.recommendNightFilter)
        assertFalse(decision.enableDataSaver)
        assertNull(decision.preloadPageCap)
    }
}
