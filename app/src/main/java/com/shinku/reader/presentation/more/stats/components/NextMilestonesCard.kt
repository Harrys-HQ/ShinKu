package com.shinku.reader.presentation.more.stats.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shinku.reader.domain.history.model.Badge
import com.shinku.reader.presentation.core.components.SanctuaryProgressBar
import com.shinku.reader.presentation.core.components.SanctuarySectionHeader
import com.shinku.reader.presentation.core.theme.SanctuaryBrushes
import com.shinku.reader.presentation.core.theme.SanctuaryShapes

internal fun selectNextUpBadges(badges: List<Badge>, limit: Int = 2): List<Badge> {
    val unearned = badges.filter { !it.isEarned }
    if (unearned.isEmpty()) return emptyList()
    val inProgress = unearned.filter { it.progress > 0f }.sortedByDescending { it.progress }
    return (if (inProgress.isNotEmpty()) inProgress else unearned).take(limit)
}

@Composable
fun NextMilestonesCard(
    badges: List<Badge>,
    onViewAllBadges: () -> Unit,
    onBadgeClick: (Badge) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val nextUp = remember(badges) { selectNextUpBadges(badges) }
    if (nextUp.isEmpty()) return

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SanctuaryShapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
        border = SanctuaryBrushes.subtleBorder(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                SanctuarySectionHeader(
                    title = "Next Milestones",
                    overline = "ALMOST UNLOCKED",
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    onClick = onViewAllBadges,
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        text = "View all badges",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            nextUp.forEach { badge ->
                Surface(
                    shape = SanctuaryShapes.medium,
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.65f),
                    border = SanctuaryBrushes.subtleBorder(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(SanctuaryShapes.medium)
                        .clickable { onBadgeClick(badge) },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = badge.name,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = badge.progressText,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Text(
                            text = badge.hint,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        SanctuaryProgressBar(
                            progress = badge.progress,
                            height = 5.dp,
                        )
                    }
                }
            }
        }
    }
}
