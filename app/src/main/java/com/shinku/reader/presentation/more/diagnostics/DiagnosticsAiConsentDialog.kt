package com.shinku.reader.presentation.more.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.shinku.reader.i18n.MR
import com.shinku.reader.domain.diagnostics.AppDiagnosticsReport
import com.shinku.reader.domain.diagnostics.DiagnosticReportBuilder
import com.shinku.reader.domain.diagnostics.DiagnosticSectionId
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.theme.SanctuaryShapes

@Composable
fun DiagnosticsAiConsentDialog(
    destination: String,
    report: AppDiagnosticsReport,
    onConfirm: (Set<DiagnosticSectionId>) -> Unit,
    onDismissRequest: () -> Unit,
) {
    var selected by remember(report) { mutableStateOf(emptySet<DiagnosticSectionId>()) }
    val prompt = remember(report, selected) { DiagnosticReportBuilder.buildAiAdvisoryPrompt(report, selected) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    AlertDialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        shape = SanctuaryShapes.hero,
        title = { Text(stringResource(MR.strings.diagnostics_ai_consent_title)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(MR.strings.diagnostics_ai_consent_destination, destination),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                report.checks.forEach { check ->
                    val checked = check.id in selected
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(checked, role = Role.Checkbox) {
                            selected = if (it) selected + check.id else selected - check.id
                        },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked, onCheckedChange = null)
                        Text(check.title)
                    }
                }
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(stringResource(MR.strings.action_cancel), maxLines = 1, softWrap = false)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) onConfirm(selected)
                },
                enabled = selected.isNotEmpty(),
            ) {
                Text(stringResource(MR.strings.diagnostics_ai_send), maxLines = 1, softWrap = false)
            }
        },
    )
}
