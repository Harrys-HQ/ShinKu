package com.shinku.reader.presentation.browse.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.core.components.material.padding
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.theme.SanctuaryBrushes
import com.shinku.reader.presentation.core.theme.SanctuaryShapes

object DiscoverClarityHelper {

    fun fallbackBannerMessage(activeSourceCount: Int, failedSourceCount: Int): String {
        return when {
            activeSourceCount == 0 ->
                "Showing picks from your library — no active sources installed or enabled."
            failedSourceCount > 0 ->
                "Showing picks from your library — $failedSourceCount active ${if (failedSourceCount == 1) "source" else "sources"} could not be reached."
            else ->
                "Showing picks from your library while live sources load or are unavailable."
        }
    }

    fun forYouSubtitle(isLibraryFallback: Boolean, topUserGenres: List<String>): String {
        return when {
            isLibraryFallback -> "From your library while live sources are unavailable"
            topUserGenres.isNotEmpty() -> "Because you read ${topUserGenres.take(2).joinToString(" & ")}"
            else -> "Based on your reading genres"
        }
    }

    fun genreHighlightSubtitle(genreTitle: String, isLibraryFallback: Boolean): String {
        return if (isLibraryFallback) {
            "From your library in $genreTitle"
        } else {
            "New chapters and popular picks in $genreTitle"
        }
    }
}

@Composable
fun DiscoverLibraryFallbackBanner(
    message: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = MaterialTheme.padding.medium,
                vertical = MaterialTheme.padding.extraSmall,
            ),
        shape = SanctuaryShapes.card,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = SanctuaryBrushes.subtleBorder(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.CloudOff,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(MR.strings.action_retry))
            }
        }
    }
}
