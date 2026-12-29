package com.shinku.reader.presentation.more.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shinku.reader.domain.history.model.SanctuaryLevelInfo
import com.shinku.reader.presentation.core.theme.SanctuaryBrushes
import com.shinku.reader.presentation.core.theme.SanctuaryShapes

@Composable
fun ShieldBreakdownDialog(
    currentStreak: Int,
    levelInfo: SanctuaryLevelInfo,
    onDismiss: () -> Unit,
) {
    val milestoneCount = currentStreak / 7
    val daysToNextMilestone = 7 - (currentStreak % 7)
    val shieldQuests = levelInfo.dailyQuests.filter { it.grantsShield }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = SanctuaryShapes.card,
        icon = {
            Icon(
                imageVector = Icons.Outlined.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp),
            )
        },
        title = {
            Text(
                text = "Streak Shields (${levelInfo.streakShields} / 5)",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Streak shields automatically bridge a single missed day so your daily reading streak stays intact.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Surface(
                    shape = SanctuaryShapes.medium,
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    border = SanctuaryBrushes.subtleBorder(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        BreakdownRow(label = "Base shield", value = "+1")
                        BreakdownRow(
                            label = "7-day streak milestones",
                            subtitle = "Next milestone in ${daysToNextMilestone}d",
                            value = "+$milestoneCount",
                        )
                        if (levelInfo.bonusShields > 0) {
                            BreakdownRow(
                                label = "Carried-over quest shields",
                                subtitle = "Earned from recent check-ins & 15m focus",
                                value = "+${levelInfo.bonusShields}",
                                highlighted = true,
                            )
                        }
                        shieldQuests.forEach { quest ->
                            BreakdownRow(
                                label = quest.title,
                                value = if (quest.isCompleted) "+1" else "0 / 1",
                                highlighted = quest.isCompleted,
                            )
                        }
                        if (levelInfo.shieldProtectedDays > 0) {
                            HorizontalDivider()
                            BreakdownRow(
                                label = "Bridging missed days",
                                value = "-${levelInfo.shieldProtectedDays}",
                                isDeduction = true,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Got it")
            }
        },
    )
}

@Composable
private fun BreakdownRow(
    label: String,
    value: String,
    subtitle: String? = null,
    highlighted: Boolean = false,
    isDeduction: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = if (highlighted) FontWeight.Bold else FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = when {
                isDeduction -> MaterialTheme.colorScheme.error
                highlighted -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
        )
    }
}
