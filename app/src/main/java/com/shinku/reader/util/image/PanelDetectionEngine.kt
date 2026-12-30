package com.shinku.reader.util.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.RectF

class PanelDetectionEngine(
    context: Context,
) {
    private val modelManager = AiPanelModelManager(context)
    private val aiDetector = OnDevicePanelDetector(modelManager)
    private val heuristicDetector = PanelDetector()

    fun detect(bitmap: Bitmap, isRtl: Boolean, useAi: Boolean): List<RectF> {
        if (useAi && modelManager.isModelReady()) {
            val aiPanels = aiDetector.detect(bitmap, isRtl = isRtl)
            if (!aiPanels.isNullOrEmpty()) {
                return aiPanels
            }
        }
        return heuristicDetector.detect(bitmap, isRtl = isRtl)
    }

    fun close() {
        aiDetector.close()
    }
}
