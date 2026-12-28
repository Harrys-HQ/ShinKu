package com.shinku.reader.presentation.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import com.shinku.reader.presentation.category.components.AiCategorizerOptionsCard
import com.shinku.reader.presentation.category.components.PreviewSummaryCard
import com.shinku.reader.presentation.category.components.StatusOrganizerCard
import com.shinku.reader.presentation.category.components.TargetCategoriesCard
import com.shinku.reader.presentation.components.AppBar
import com.shinku.reader.presentation.core.components.material.Scaffold
import com.shinku.reader.presentation.core.components.material.padding
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.screens.LoadingScreen
import com.shinku.reader.presentation.core.theme.SanctuaryShapes
import com.shinku.reader.ui.category.SmartCategorizerScreenModel

@Composable
internal fun SmartCategorizerContent(
    state: SmartCategorizerScreenModel.State,
    onNavigateUp: () -> Unit,
    onOpenCategories: () -> Unit,
    onSelectMode: (SmartCategorizerScreenModel.Mode) -> Unit,
    onToggleCategory: (Long) -> Unit,
    onSelectAllCategories: () -> Unit,
    onClearCategories: () -> Unit,
    onSelectScope: (AiCustomCategorizer.Scope) -> Unit,
    onSelectApplyMode: (AiCustomCategorizer.ApplyMode) -> Unit,
    onRunAiPreview: () -> Unit,
    onToggleApproval: (Long, Long) -> Unit,
    onApplyPreview: () -> Unit,
    onDiscardPreview: () -> Unit,
    onUndoLastApply: () -> Unit,
    onRunStatusOrganizer: () -> Unit,
) {
    Scaffold(
        topBar = { scrollBehavior ->
            AppBar(
                title = stringResource(MR.strings.pref_smart_categorizer),
                navigateUp = onNavigateUp,
                scrollBehavior = scrollBehavior,
            )
        },
    ) { paddingValues ->
        if (state.isLoading) {
            LoadingScreen(Modifier.padding(paddingValues))
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues),
            contentPadding = PaddingValues(
                horizontal = MaterialTheme.padding.medium,
                vertical = MaterialTheme.padding.medium,
            ),
            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
        ) {
            item(key = "mode-selector") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val modes = SmartCategorizerScreenModel.Mode.entries
                    modes.forEachIndexed { index, mode ->
                        SegmentedButton(
                            selected = state.mode == mode,
                            onClick = { onSelectMode(mode) },
                            shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text(
                                text = stringResource(
                                    when (mode) {
                                        SmartCategorizerScreenModel.Mode.AI_CUSTOM -> MR.strings.smart_categorizer_mode_ai
                                        SmartCategorizerScreenModel.Mode.STATUS_ORGANIZER -> MR.strings.smart_categorizer_mode_status
                                    },
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (state.mode == SmartCategorizerScreenModel.Mode.STATUS_ORGANIZER) {
                item(key = "status-organizer") {
                    StatusOrganizerCard(onRunStatusOrganizer = onRunStatusOrganizer)
                }
                return@LazyColumn
            }

            if (state.undoSnapshot != null) {
                item(key = "undo-banner") {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = SanctuaryShapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = stringResource(
                                    MR.strings.smart_categorizer_applied_count,
                                    state.undoSnapshot.previousCategoriesByMangaId.size,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = onUndoLastApply,
                                enabled = !state.isRunning,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(MR.strings.smart_categorizer_undo_action))
                            }
                        }
                    }
                }
            }

            if (!state.isAiConfigured) {
                item(key = "ai-not-configured") {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = SanctuaryShapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stringResource(MR.strings.smart_categorizer_ai_not_configured),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(MaterialTheme.padding.medium),
                        )
                    }
                }
            }

            if (state.categories.isEmpty()) {
                item(key = "no-categories") {
                    ElevatedCard(
                        shape = SanctuaryShapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(MaterialTheme.padding.medium),
                            verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                        ) {
                            Text(
                                text = stringResource(MR.strings.smart_categorizer_no_categories),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            OutlinedButton(
                                onClick = onOpenCategories,
                                modifier = Modifier.heightIn(min = 48.dp),
                            ) {
                                Text(stringResource(MR.strings.smart_categorizer_manage_categories))
                            }
                        }
                    }
                }
                return@LazyColumn
            }

            item(key = "target-categories") {
                TargetCategoriesCard(
                    state = state,
                    onToggleCategory = onToggleCategory,
                    onSelectAllCategories = onSelectAllCategories,
                    onClearCategories = onClearCategories,
                )
            }

            item(key = "options") {
                AiCategorizerOptionsCard(
                    scope = state.scope,
                    applyMode = state.applyMode,
                    onSelectScope = onSelectScope,
                    onSelectApplyMode = onSelectApplyMode,
                )
            }

            item(key = "run-preview") {
                Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                    Button(
                        onClick = onRunAiPreview,
                        enabled = !state.isRunning && state.isAiConfigured && state.selectedCategoryIds.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(MR.strings.smart_categorizer_preview_action))
                    }
                    if (state.isRunning) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        state.batchProgress?.let { (current, total) ->
                            Text(
                                text = stringResource(MR.strings.smart_categorizer_running_batch, current, total),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    state.errorMessage?.let { error ->
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            val preview = state.preview
            if (preview != null) {
                item(key = "preview-header") {
                    PreviewSummaryCard(
                        preview = preview,
                        approvedCount = preview.assignments.count { assignment ->
                            assignment.categoryIds.any { (assignment.mangaId to it) in state.approvedKeys }
                        },
                        isRunning = state.isRunning,
                        onApply = onApplyPreview,
                        onDiscard = onDiscardPreview,
                    )
                }

                if (preview.assignments.isEmpty()) {
                    item(key = "preview-empty") {
                        Text(
                            text = stringResource(MR.strings.smart_categorizer_preview_empty),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    preview.targetCategories.forEach { category ->
                        val members = preview.assignments.filter { category.id in it.categoryIds }
                        if (members.isNotEmpty()) {
                            item(key = "cat-header-${category.id}") {
                                Text(
                                    text = "${category.name} (${members.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(top = MaterialTheme.padding.small),
                                )
                            }
                            items(
                                items = members,
                                key = { "preview-${category.id}-${it.mangaId}" },
                            ) { assignment ->
                                val checked = (assignment.mangaId to category.id) in state.approvedKeys
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .toggleable(
                                            value = checked,
                                            role = Role.Checkbox,
                                            onValueChange = { onToggleApproval(assignment.mangaId, category.id) },
                                        )
                                        .padding(horizontal = MaterialTheme.padding.extraSmall),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Checkbox(checked = checked, onCheckedChange = null)
                                    Text(
                                        text = assignment.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(start = MaterialTheme.padding.small),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
