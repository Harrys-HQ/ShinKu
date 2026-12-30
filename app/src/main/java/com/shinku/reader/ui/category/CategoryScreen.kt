package com.shinku.reader.ui.category

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.util.fastMap
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.presentation.category.CategoryScreen
import com.shinku.reader.presentation.category.components.CategoryCreateDialog
import com.shinku.reader.presentation.category.components.CategoryDeleteDialog
import com.shinku.reader.presentation.category.components.CategoryRenameDialog
import com.shinku.reader.presentation.util.Screen
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.util.system.toast
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.collectLatest
import com.shinku.reader.presentation.core.screens.LoadingScreen

class CategoryScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val screenModel = rememberScreenModel { CategoryScreenModel() }
        val snackbarHostState = remember { SnackbarHostState() }

        val state by screenModel.state.collectAsState()

        if (state is CategoryScreenState.Loading) {
            LoadingScreen()
            return
        }

        val successState = state as CategoryScreenState.Success

        CategoryScreen(
            state = successState,
            onClickCreate = { screenModel.showDialog(CategoryDialog.Create) },
            onClickRename = { screenModel.showDialog(CategoryDialog.Rename(it)) },
            onClickDelete = { screenModel.showDialog(CategoryDialog.Delete(it)) },
            onChangeOrder = screenModel::changeOrder,
            navigateUp = navigator::pop,
            onClickSetParent = { screenModel.showDialog(CategoryDialog.SetParent(it)) },
            onClickSmartCategorizer = { navigator.push(SmartCategorizerScreen()) },
            snackbarHostState = snackbarHostState,
            onSort = screenModel::sortCategories,
            onToggleSelect = screenModel::toggleSelection,
            onSelectAll = screenModel::selectAll,
            onClearSelection = screenModel::clearSelection,
            onBulkDelete = {
                if (successState.selectedIds.isNotEmpty()) {
                    screenModel.showDialog(CategoryDialog.BulkDelete(successState.selectedIds.size))
                }
            },
        )

        when (val dialog = successState.dialog) {
            null -> {}
            CategoryDialog.Create -> {
                CategoryCreateDialog(
                    onDismissRequest = screenModel::dismissDialog,
                    onCreate = screenModel::createCategory,
                    categories = successState.categories.fastMap { it.name }.toImmutableList(),
                )
            }
            is CategoryDialog.Rename -> {
                CategoryRenameDialog(
                    onDismissRequest = screenModel::dismissDialog,
                    onRename = { screenModel.renameCategory(dialog.category, it) },
                    categories = successState.categories.fastMap { it.name }.toImmutableList(),
                    category = dialog.category.name,
                )
            }
            is CategoryDialog.Delete -> {
                CategoryDeleteDialog(
                    onDismissRequest = screenModel::dismissDialog,
                    onDelete = { screenModel.deleteCategory(dialog.category.id) },
                    category = dialog.category.name,
                )
            }
            is CategoryDialog.BulkDelete -> {
                AlertDialog(
                    onDismissRequest = screenModel::dismissDialog,
                    title = { Text("Delete ${dialog.count} categories?") },
                    text = { Text("Manga in these categories will be moved to Default if they have no other category. You can undo right after.") },
                    confirmButton = {
                        TextButton(onClick = screenModel::deleteSelectedCategories) {
                            Text(stringResource(MR.strings.action_delete))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = screenModel::dismissDialog) {
                            Text(stringResource(MR.strings.action_cancel))
                        }
                    },
                )
            }
            is CategoryDialog.SetParent -> {
                val selected = dialog.category
                val parents = if (successState.categories.any { it.parentId == selected.id }) {
                    emptyList()
                } else {
                    successState.categories.filter { it.id != selected.id && it.parentId == null }
                }
                AlertDialog(
                    onDismissRequest = screenModel::dismissDialog,
                    title = { Text(stringResource(MR.strings.category_parent_title)) },
                    text = {
                        LazyColumn {
                            item {
                                DropdownMenuItem(
                                    text = { Text(stringResource(MR.strings.category_parent_none)) },
                                    onClick = { screenModel.setParent(selected, null) },
                                )
                            }
                            items(parents, key = { it.id }) { parent ->
                                DropdownMenuItem(
                                    text = { Text(parent.name) },
                                    onClick = { screenModel.setParent(selected, parent.id) },
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = screenModel::dismissDialog) { Text(stringResource(MR.strings.action_cancel)) }
                    },
                )
            }
        }

        LaunchedEffect(Unit) {
            screenModel.events.collectLatest { event ->
                when (event) {
                    is CategoryEvent.LocalizedMessage -> context.toast(event.stringRes)
                    is CategoryEvent.CategoriesDeleted -> {
                        val result = snackbarHostState.showSnackbar(
                            message = "Deleted ${event.count} ${if (event.count == 1) "category" else "categories"}",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Long,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            screenModel.undoLastDelete()
                        }
                    }
                }
            }
        }
    }
}
