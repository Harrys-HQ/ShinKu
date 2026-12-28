package com.shinku.reader.presentation.reader

import androidx.annotation.ColorInt
import androidx.annotation.IntRange
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.abs

internal fun blueLightFilterColor(intensity: Int): Color? {
    if (intensity <= 0) return null
    val alpha = (intensity.coerceIn(1, 100) / 100f) * 0.55f
    return Color(red = 1f, green = 0.62f, blue = 0.18f, alpha = alpha)
}

@Composable
fun ReaderContentOverlay(
    @IntRange(from = -100, to = 100) brightness: Int,
    @ColorInt color: Int?,
    colorBlendMode: BlendMode?,
    @IntRange(from = 0, to = 100) blueLightIntensity: Int = 0,
    modifier: Modifier = Modifier,
) {
    if (brightness < 0) {
        val brightnessAlpha = remember(brightness) {
            abs(brightness) / 100f
        }

        Canvas(
            modifier = modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = brightnessAlpha
                },
        ) {
            drawRect(Color.Black)
        }
    }

    val blueLightColor = remember(blueLightIntensity) {
        blueLightFilterColor(blueLightIntensity)
    }
    if (blueLightColor != null) {
        Canvas(
            modifier = modifier
                .fillMaxSize(),
        ) {
            drawRect(
                color = blueLightColor,
                blendMode = BlendMode.SrcOver,
            )
        }
    }

    if (color != null) {
        Canvas(
            modifier = modifier
                .fillMaxSize(),
        ) {
            drawRect(
                color = Color(color),
                blendMode = colorBlendMode ?: BlendMode.SrcOver,
            )
        }
    }
}
