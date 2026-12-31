package com.shinku.reader.domain.adaptive

data class DeviceContextSnapshot(
    val hourOfDay: Int,
    val isMeteredNetwork: Boolean,
    val isPowerSaveMode: Boolean,
    val batteryPercent: Int,
)

data class AdaptivePresetConfig(
    val nightPresetEnabled: Boolean,
    val meteredDataSaverEnabled: Boolean,
    val batterySaverCapsEnabled: Boolean,
    val nightStartHour: Int = 22,
    val nightEndHour: Int = 6,
)

data class EffectiveAdaptiveDecision(
    val recommendNightFilter: Boolean,
    val enableDataSaver: Boolean,
    val preloadPageCap: Int?,
)

object AdaptivePresetEvaluator {

    fun evaluate(
        context: DeviceContextSnapshot,
        config: AdaptivePresetConfig,
        userVetoedNight: Boolean = false,
        userVetoedDataSaver: Boolean = false,
        userVetoedBatteryCap: Boolean = false,
    ): EffectiveAdaptiveDecision {
        val isNight = if (config.nightStartHour >= config.nightEndHour) {
            context.hourOfDay >= config.nightStartHour || context.hourOfDay < config.nightEndHour
        } else {
            context.hourOfDay in config.nightStartHour until config.nightEndHour
        }

        val recommendNight = config.nightPresetEnabled && isNight && !userVetoedNight
        val enableDataSaver = config.meteredDataSaverEnabled && context.isMeteredNetwork && !userVetoedDataSaver
        val batteryLowOrSaver = context.isPowerSaveMode || context.batteryPercent in 0..20
        val preloadCap = if (config.batterySaverCapsEnabled && batteryLowOrSaver && !userVetoedBatteryCap) {
            2
        } else {
            null
        }

        return EffectiveAdaptiveDecision(
            recommendNightFilter = recommendNight,
            enableDataSaver = enableDataSaver,
            preloadPageCap = preloadCap,
        )
    }
}
