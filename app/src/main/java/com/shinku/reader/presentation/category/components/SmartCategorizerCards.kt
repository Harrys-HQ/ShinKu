package com.shinku.reader.presentation.category.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.shinku.reader.domain.category.interactor.AiCustomCategorizer
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.core.components.material.padding
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.theme.SanctuaryShapes
import com.shinku.reader.ui.category.SmartCategorizerScreenModel

@Composable
internal fun StatusOrganizerCard(onRunStatusOrganizer: () -> Unit) {
    ElevatedCard(shape = SanctuaryShapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        ) {
            Text(
                text = stringResource(MR.strings.smart_categorizer_status_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = stringResource(MR.strings.smart_categorizer_status_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
                onClick = onRunStatusOrganizer,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) {
                Text(stringResource(MR.strings.action_start_smart_categorizer))
            }
        }
    }
}

@Composable
internal fun TargetCategoriesCard(
    state: SmartCategorizerScreenModel.State,
    onToggleCategory: (Long) -> Unit,
    onSelectAllCategories: () -> Unit,
    onClearCategories: () -> Unit,
) {
    ElevatedCard(shape = SanctuaryShapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(MaterialTheme.padding.medium)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = stringResource(MR.strings.smart_categorizer_target_categories),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
                    TextButton(onClick = onSelectAllCategories, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(MR.strings.smart_categorizer_select_all))
                    }
                    TextButton(onClick = onClearCategories, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text(stringResource(MR.strings.smart_categorizer_clear))
                    }
                }
            }
            state.categories.forEach { category ->
                val checked = category.id in state.selectedCategoryIds
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .toggleable(
                            value = checked,
                            role = Role.Checkbox,
                            onValueChange = { onToggleCategory(category.id) },
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Text(
                        text = category.name,
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = MaterialTheme.padding.small),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AiCategorizerOptionsCard(
    scope: AiCustomCategorizer.Scope,
    applyMode: AiCustomCategorizer.ApplyMode,
    onSelectScope: (AiCustomCategorizer.Scope) -> Unit,
    onSelectApplyMode: (AiCustomCategorizer.ApplyMode) -> Unit,
) {
    ElevatedCard(shape = SanctuaryShapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(MR.strings.smart_categorizer_scope_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
            ) {
                FilterChip(
                    selected = scope == AiCustomCategorizer.Scope.OUTSIDE_SELECTED,
                    onClick = { onSelectScope(AiCustomCategorizer.Scope.OUTSIDE_SELECTED) },
                    label = { Text(stringResource(MR.strings.smart_categorizer_scope_outside)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = scope == AiCustomCategorizer.Scope.ALL_LIBRARY,
                    onClick = { onSelectScope(AiCustomCategorizer.Scope.ALL_LIBRARY) },
                    label = { Text(stringResource(MR.strings.smart_categorizer_scope_all)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            Spacer(Modifier.height(MaterialTheme.padding.extraSmall))
            Text(
                text = stringResource(MR.strings.smart_categorizer_apply_mode_title),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall),
            ) {
                FilterChip(
                    selected = applyMode == AiCustomCategorizer.ApplyMode.ADD_TO_EXISTING,
                    onClick = { onSelectApplyMode(AiCustomCategorizer.ApplyMode.ADD_TO_EXISTING) },
                    label = { Text(stringResource(MR.strings.smart_categorizer_apply_add)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
                FilterChip(
                    selected = applyMode == AiCustomCategorizer.ApplyMode.REPLACE_SELECTED,
                    onClick = { onSelectApplyMode(AiCustomCategorizer.ApplyMode.REPLACE_SELECTED) },
                    label = { Text(stringResource(MR.strings.smart_categorizer_apply_replace)) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

@Composable
internal fun PreviewSummaryCard(
    preview: AiCustomCategorizer.PreviewResult,
    approvedCount: Int,
    isRunning: Boolean,
    onApply: () -> Unit,
    onDiscard: () -> Unit,
) {
    ElevatedCard(shape = SanctuaryShapes.medium, modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(MaterialTheme.padding.medium),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
        ) {
            Text(
                text = stringResource(
                    MR.strings.smart_categorizer_preview_summary,
                    preview.totalEvaluated,
                    preview.unmatchedCount,
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
            ) {
                Button(
                    onClick = onApply,
                    enabled = !isRunning && approvedCount > 0,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(MR.strings.smart_categorizer_apply_action, approvedCount))
                }
                OutlinedButton(
                    onClick = onDiscard,
                    enabled = !isRunning,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(MR.strings.smart_categorizer_discard_action))
                }
            }
        }
    }
}

