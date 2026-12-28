package com.shinku.reader.presentation.more.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shinku.reader.domain.history.model.StreakStatus
import com.shinku.reader.presentation.core.theme.SanctuaryShapes

@Composable
fun StreakStatusBanner(
    currentStreak: Int,
    streakStatus: StreakStatus,
    streakShields: Int,
    dailyCheckInDone: Boolean,
    onDailyCheckIn: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    if (streakStatus != StreakStatus.AT_RISK && streakStatus != StreakStatus.SHIELD_ACTIVE) {
        return
    }

    val isUrgent = streakStatus == StreakStatus.SHIELD_ACTIVE || streakShields == 0
    val containerColor = if (isUrgent) {
        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
    }
    val contentColor = if (isUrgent) {
        MaterialTheme.colorScheme.onErrorContainer
    } else {
        MaterialTheme.colorScheme.onTertiaryContainer
    }
    val borderColor = if (isUrgent) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
    }

    val message = when {
        streakStatus == StreakStatus.SHIELD_ACTIVE ->
            "Shield active · Read or check in today before midnight to save your ${currentStreak}d streak"
        streakShields == 0 ->
            "Streak at risk · Read or check in today to keep your ${currentStreak}d streak"
        else -> {
            val shieldWord = if (streakShields == 1) "shield" else "shields"
            "Read or check in today to keep your ${currentStreak}d streak ($streakShields $shieldWord ready)"
        }
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SanctuaryShapes.medium,
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = if (streakStatus == StreakStatus.SHIELD_ACTIVE) {
                    Icons.Outlined.Shield
                } else {
                    Icons.Outlined.WarningAmber
                },
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = contentColor,
                modifier = Modifier.weight(1f),
            )
            if (!dailyCheckInDone && onDailyCheckIn != null) {
                FilledTonalButton(
                    onClick = onDailyCheckIn,
                    shape = SanctuaryShapes.pill,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier.heightIn(min = 44.dp),
                ) {
                    Text(
                        text = "Check In",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    )
                }
            }
        }
    }
}
