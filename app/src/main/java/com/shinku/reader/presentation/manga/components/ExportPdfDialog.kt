package com.shinku.reader.presentation.manga.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.shinku.reader.data.export.ChapterPdfExporter
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.core.i18n.stringResource

@Composable
fun ExportPdfConfirmDialog(
    chapterName: String,
    pageCount: Int,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    val estimatedMb = ChapterPdfExporter.estimatePdfSizeMb(pageCount)
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text("Export chapter to PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "$chapterName • $pageCount pages (~$estimatedMb MB)",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (pageCount >= 40) {
                    Text(
                        text = "Large chapter: exporting may take a moment and produce a large PDF file.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    text = "This creates a standalone PDF document. It is not a ShinKu library backup and does not include your database or reading progress.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("Export PDF")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}

@Composable
fun ExportPdfProgressDialog(
    chapterName: String,
    current: Int,
    total: Int,
    onCancel: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false),
        title = { Text("Exporting PDF") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "$chapterName — page $current of $total",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (total > 0) {
                    LinearProgressIndicator(
                        progress = { (current.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(MR.strings.action_cancel))
            }
        },
    )
}
