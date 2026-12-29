package com.shinku.reader.presentation.more.stats.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.core.components.SanctuarySectionHeader
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.theme.SanctuaryBrushes
import com.shinku.reader.presentation.core.theme.SanctuaryShapes
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date

@Composable
fun ActivityHeatmapCard(
    dailyHistory: Map<Date, Long>,
    modifier: Modifier = Modifier,
) {
    var weeks by rememberSaveable { mutableIntStateOf(12) }
    var selectedDayIdx by remember(weeks) { mutableStateOf<Int?>(null) }
    val daysPerWeek = 7
    val totalDays = weeks * daysPerWeek
    val today = LocalDate.now()
    val zone = ZoneId.systemDefault()
    val days = remember(dailyHistory, weeks, today, zone) {
        readingActivityDays(dailyHistory, totalDays, today, zone)
    }
    val maximum = days.filter { it.duration > 1L }.maxOfOrNull { it.duration }?.coerceAtLeast(1L) ?: 1L
    val gridData = days.map { day ->
        when {
            day.duration <= 0L -> 0f
            day.duration == 1L -> -1f // Check-in-only day
            else -> (day.duration.toFloat() / maximum).coerceIn(0.24f, 1f)
        }
    }
    val activeDaysInRange = days.count { it.duration > 0L }
    val formatter = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM)
    val dateRange = "${days.first().date.format(formatter)} – ${today.format(formatter)}"
    val minuteLabel = stringResource(MR.strings.journey_minutes_short)
    val chartDescription = days.joinToString("; ") {
        "${it.date.format(formatter)}: ${it.duration / 60_000} $minuteLabel"
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = SanctuaryShapes.card,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.28f),
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = SanctuaryBrushes.subtleBorder(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SanctuarySectionHeader(
                    title = stringResource(MR.strings.journey_reading_activity),
                    overline = "CONSISTENCY HEATMAP",
                )
                Surface(
                    shape = SanctuaryShapes.pill,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = stringResource(MR.strings.journey_activity_summary, activeDaysInRange, totalDays),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Text(dateRange, style = MaterialTheme.typography.bodySmall)
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(1, 4, 12).forEach { range ->
                    FilterChip(
                        selected = weeks == range,
                        onClick = { weeks = range },
                        label = { Text(stringResource(MR.strings.journey_activity_days, range * 7)) },
                        shape = SanctuaryShapes.pill,
                        modifier = Modifier.heightIn(min = 48.dp),
                    )
                }
            }
            if (activeDaysInRange == 0) {
                Text(stringResource(MR.strings.journey_activity_empty), style = MaterialTheme.typography.bodySmall)
            }

            val primaryColor = MaterialTheme.colorScheme.primary
            val emptyColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.height(104.dp).width(14.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text("M", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("W", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("F", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Canvas(
                    modifier = Modifier
                        .weight(1f)
                        .height(104.dp)
                        .semantics { contentDescription = chartDescription }
                        .pointerInput(weeks, days) {
                            detectTapGestures { offset ->
                                val gap = 4.dp.toPx()
                                val cellWidth = (size.width - gap * (weeks - 1)) / weeks
                                val cellHeight = (size.height - gap * (daysPerWeek - 1)) / daysPerWeek
                                val w = (offset.x / (cellWidth + gap)).toInt().coerceIn(0, weeks - 1)
                                val d = (offset.y / (cellHeight + gap)).toInt().coerceIn(0, daysPerWeek - 1)
                                val idx = w * daysPerWeek + d
                                selectedDayIdx = if (selectedDayIdx == idx) null else idx
                            }
                        },
                ) {
                    val gap = 4.dp.toPx()
                    val cellWidth = (size.width - gap * (weeks - 1)) / weeks
                    val cellHeight = (size.height - gap * (daysPerWeek - 1)) / daysPerWeek
                    val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())

                    for (w in 0 until weeks) {
                        for (d in 0 until daysPerWeek) {
                            val idx = w * daysPerWeek + d
                            val intensity = gridData.getOrElse(idx) { 0f }
                            val topLeft = Offset(w * (cellWidth + gap), d * (cellHeight + gap))
                            val cellSize = Size(cellWidth, cellHeight)
                            when {
                                intensity < 0f -> {
                                    // Check-in-only day: faint fill + crisp outline
                                    drawRoundRect(
                                        color = primaryColor.copy(alpha = 0.12f),
                                        topLeft = topLeft,
                                        size = cellSize,
                                        cornerRadius = corner,
                                    )
                                    drawRoundRect(
                                        color = primaryColor.copy(alpha = 0.7f),
                                        topLeft = topLeft,
                                        size = cellSize,
                                        cornerRadius = corner,
                                        style = Stroke(width = 1.4.dp.toPx()),
                                    )
                                }
                                intensity <= 0f -> {
                                    drawRoundRect(
                                        color = emptyColor,
                                        topLeft = topLeft,
                                        size = cellSize,
                                        cornerRadius = corner,
                                    )
                                }
                                else -> {
                                    drawRoundRect(
                                        color = primaryColor.copy(alpha = intensity),
                                        topLeft = topLeft,
                                        size = cellSize,
                                        cornerRadius = corner,
                                    )
                                }
                            }
                            if (selectedDayIdx == idx) {
                                drawRoundRect(
                                    color = primaryColor,
                                    topLeft = topLeft,
                                    size = cellSize,
                                    cornerRadius = corner,
                                    style = Stroke(width = 2.dp.toPx()),
                                )
                            }
                        }
                    }
                }
            }

            selectedDayIdx?.let { idx ->
                days.getOrNull(idx)?.let { day ->
                    val detailText = when {
                        day.duration <= 0L -> "${day.date.format(formatter)} · No activity"
                        day.duration == 1L -> "${day.date.format(formatter)} · Checked in"
                        else -> {
                            val mins = (day.duration / 60_000L).coerceAtLeast(1L)
                            "${day.date.format(formatter)} · ${mins}$minuteLabel read"
                        }
                    }
                    Surface(
                        shape = SanctuaryShapes.pill,
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                    ) {
                        Text(
                            text = detailText,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Text(
                text = stringResource(MR.strings.journey_activity_legend),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
