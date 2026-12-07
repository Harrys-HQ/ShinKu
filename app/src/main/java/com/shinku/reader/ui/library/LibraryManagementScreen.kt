package com.shinku.reader.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.feature.migration.config.MigrationConfigScreen
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.library.management.LibraryManagementContent
import com.shinku.reader.presentation.library.management.LibraryManagementTab
import com.shinku.reader.presentation.util.Screen
import com.shinku.reader.ui.manga.MangaScreen

class LibraryManagementScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val screenModel = rememberScreenModel { LibraryManagementScreenModel() }
        val state by screenModel.state.collectAsState()
        var selectedTab by rememberSaveable { mutableStateOf(LibraryManagementTab.DUPLICATES) }

        LibraryManagementContent(
            state = state,
            selectedTab = selectedTab,
            onSelectTab = { selectedTab = it },
            onNavigateUp = navigator::pop,
            getSourceName = screenModel::getSourceName,
            onOpenManga = { navigator.push(MangaScreen(it.id)) },
            onGroupAll = screenModel::groupDuplicates,
            onIgnoreDuplicateGroup = screenModel::ignoreDuplicateGroup,
            onRequestRemoveMember = screenModel::requestRemoveFromMergeGroup,
            onEditGroupDisplay = screenModel::editGroupDisplay,
            onRequestResetIgnored = screenModel::requestResetIgnored,
            onOpenAiGroups = { navigator.push(AiLibraryGroupsScreen()) },
            onMigrateManga = { navigator.push(MigrationConfigScreen(listOf(it.id))) },
            onMigrateAll = { entries -> navigator.push(MigrationConfigScreen(entries.map { it.id })) },
        )

        when (val dialog = state.dialog) {
            is LibraryManagementScreenModel.Dialog.EditGroupDisplay -> {
                EditGroupDisplayDialog(
                    group = dialog.group,
                    getSourceName = screenModel::getSourceName,
                    onDismiss = screenModel::dismissDialog,
                    onSave = { title, coverId -> screenModel.saveGroupDisplay(dialog.group.groupId, title, coverId) },
                )
            }
            is LibraryManagementScreenModel.Dialog.ConfirmRemoveMember -> {
                AlertDialog(
                    onDismissRequest = screenModel::dismissDialog,
                    title = {
                        Text(text = stringResource(MR.strings.library_management_remove_member_title))
                    },
                    text = {
                        Text(
                            text = stringResource(
                                MR.strings.library_management_remove_member_message,
                                dialog.manga.manga.title,
                            ),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = { screenModel.confirmRemoveFromMergeGroup(dialog.manga.id) }) {
                            Text(text = stringResource(MR.strings.action_remove))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = screenModel::dismissDialog) {
                            Text(text = stringResource(MR.strings.action_cancel))
                        }
                    },
                )
            }
            is LibraryManagementScreenModel.Dialog.ConfirmResetIgnored -> {
                AlertDialog(
                    onDismissRequest = screenModel::dismissDialog,
                    title = {
                        Text(text = stringResource(MR.strings.library_management_restore_ignored_title))
                    },
                    text = {
                        Text(
                            text = stringResource(
                                MR.strings.library_management_restore_ignored_message,
                                dialog.count,
                            ),
                        )
                    },
                    confirmButton = {
                        TextButton(onClick = screenModel::confirmResetIgnored) {
                            Text(text = stringResource(MR.strings.action_reset))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = screenModel::dismissDialog) {
                            Text(text = stringResource(MR.strings.action_cancel))
                        }
                    },
                )
            }
            null -> Unit
        }
    }
}

@Composable
private fun EditGroupDisplayDialog(
    group: ActiveMergeGroupUi,
    getSourceName: (Long) -> String,
    onDismiss: () -> Unit,
    onSave: (String, Long?) -> Unit,
) {
    var title by rememberSaveable(group.groupId) { mutableStateOf(group.display?.title.orEmpty()) }
    var coverId by rememberSaveable(group.groupId) {
        mutableStateOf(group.display?.coverMangaId?.takeIf { id -> group.members.any { it.id == id } })
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(MR.strings.library_management_edit_group)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(MR.strings.library_management_group_display_title)) },
                    placeholder = { Text(group.members.first().manga.title) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(MR.strings.action_edit_cover))
                GroupCoverOption(stringResource(MR.strings.label_default), coverId == null) { coverId = null }
                group.members.forEach { member ->
                    GroupCoverOption(
                        label = "${member.manga.title} · ${getSourceName(member.manga.source)}",
                        selected = member.id == coverId,
                    ) { coverId = member.id }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(title, coverId) }) { Text(stringResource(MR.strings.action_save)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}

@Composable
private fun GroupCoverOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).selectable(selected, role = Role.RadioButton, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null)
        Text(label)
    }
}
