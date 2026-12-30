package com.shinku.reader.presentation.category

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.category.components.CategoryListItem
import com.shinku.reader.presentation.components.AppBar
import com.shinku.reader.presentation.components.AppBarActions
import com.shinku.reader.presentation.core.components.material.Scaffold
import com.shinku.reader.presentation.core.components.material.padding
import com.shinku.reader.presentation.core.components.material.topSmallPaddingValues
import com.shinku.reader.presentation.core.i18n.stringResource
import com.shinku.reader.presentation.core.util.plus
import com.shinku.reader.ui.category.CategoryScreenState
import com.shinku.reader.ui.category.CategorySortMode
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun CategoryScreen(
    state: CategoryScreenState.Success,
    onClickCreate: () -> Unit,
    onClickRename: (Category) -> Unit,
    onClickDelete: (Category) -> Unit,
    onChangeOrder: (Category, Int) -> Unit,
    navigateUp: () -> Unit,
    onClickSetParent: (Category) -> Unit = {},
    onClickSmartCategorizer: () -> Unit = {},
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onSort: (CategorySortMode) -> Unit = {},
    onToggleSelect: (Long) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onBulkDelete: () -> Unit = {},
) {
    val lazyListState = rememberLazyListState()
    val selectionMode = state.selectedIds.isNotEmpty()
    Scaffold(
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = { scrollBehavior ->
            if (selectionMode) {
                AppBar(
                    title = "${state.selectedIds.size} selected",
                    navigateUp = onClearSelection,
                    navigationIcon = Icons.Outlined.Close,
                    actions = {
                        AppBarActions(
                            persistentListOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_select_all),
                                    icon = Icons.Outlined.SelectAll,
                                    onClick = onSelectAll,
                                ),
                                AppBar.Action(
                                    title = stringResource(MR.strings.action_delete),
                                    icon = Icons.Outlined.Delete,
                                    onClick = onBulkDelete,
                                ),
                            ),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            } else {
                AppBar(
                    title = stringResource(MR.strings.categories),
                    navigateUp = navigateUp,
                    actions = {
                        AppBarActions(
                            persistentListOf(
                                AppBar.Action(
                                    title = stringResource(MR.strings.pref_smart_categorizer),
                                    icon = Icons.Outlined.AutoAwesome,
                                    onClick = onClickSmartCategorizer,
                                ),
                                AppBar.OverflowAction(
                                    title = "Sort A–Z",
                                    onClick = { onSort(CategorySortMode.NAME_ASC) },
                                ),
                                AppBar.OverflowAction(
                                    title = "Sort Z–A",
                                    onClick = { onSort(CategorySortMode.NAME_DESC) },
                                ),
                                AppBar.OverflowAction(
                                    title = "Sort by newest",
                                    onClick = { onSort(CategorySortMode.NEWEST_FIRST) },
                                ),
                                AppBar.OverflowAction(
                                    title = "Sort by oldest",
                                    onClick = { onSort(CategorySortMode.OLDEST_FIRST) },
                                ),
                                AppBar.OverflowAction(
                                    title = stringResource(MR.strings.action_select_all),
                                    onClick = onSelectAll,
                                ),
                            ),
                        )
                    },
                    scrollBehavior = scrollBehavior,
                )
            }
        },
    ) { paddingValues ->
        CategoryContent(
            categories = state.categories,
            titleCounts = state.titleCounts,
            selectedIds = state.selectedIds,
            onClickCreate = onClickCreate,
            lazyListState = lazyListState,
            paddingValues = paddingValues,
            onClickRename = onClickRename,
            onClickDelete = onClickDelete,
            onChangeOrder = onChangeOrder,
            onClickSetParent = onClickSetParent,
            onToggleSelect = onToggleSelect,
        )
    }
}

@Composable
private fun CategoryContent(
    categories: ImmutableList<Category>,
    titleCounts: ImmutableMap<Long, Long>,
    selectedIds: ImmutableSet<Long> = persistentSetOf(),
    onClickCreate: () -> Unit,
    lazyListState: LazyListState,
    paddingValues: PaddingValues,
    onClickRename: (Category) -> Unit,
    onClickDelete: (Category) -> Unit,
    onChangeOrder: (Category, Int) -> Unit,
    onClickSetParent: (Category) -> Unit,
    onToggleSelect: (Long) -> Unit,
) {
    val categoriesState = remember { categories.toMutableStateList() }
    val names = remember(categories) { categories.associate { it.id to it.name } }
    val reorderableState = rememberReorderableLazyListState(lazyListState, paddingValues) { from, to ->
        // Header and Add are list items too; persist category positions, not lazy-list indices.
        val fromIndex = categoriesState.indexOfFirst { it.key == from.key }
        val toIndex = categoriesState.indexOfFirst { it.key == to.key }
        if (fromIndex >= 0 && toIndex >= 0) {
            val item = categoriesState.removeAt(fromIndex)
            categoriesState.add(toIndex, item)
            onChangeOrder(item, toIndex)
        }
    }

    LaunchedEffect(categories) {
        if (!reorderableState.isAnyItemDragging) {
            categoriesState.clear()
            categoriesState.addAll(categories)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = lazyListState,
        contentPadding = paddingValues +
            topSmallPaddingValues +
            PaddingValues(horizontal = MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        item(key = "category-intro") {
            Text(
                stringResource(MR.strings.category_organization_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 12.dp),
            )
        }
        if (categories.isEmpty()) {
            item(key = "category-empty") {
                Text(stringResource(MR.strings.information_empty_category), modifier = Modifier.padding(vertical = 16.dp))
            }
        }
        items(
            items = categoriesState,
            key = { category -> category.key },
        ) { category ->
            ReorderableItem(reorderableState, category.key) {
                CategoryListItem(
                    modifier = Modifier.animateItem(),
                    category = category,
                    titleCount = titleCounts[category.id] ?: 0L,
                    onRename = { onClickRename(category) },
                    onDelete = { onClickDelete(category) },
                    parentName = names[category.parentId],
                    onSetParent = { onClickSetParent(category) },
                    isSelected = category.id in selectedIds,
                    selectionMode = selectedIds.isNotEmpty(),
                    onToggleSelect = { onToggleSelect(category.id) },
                    onLongClick = { onToggleSelect(category.id) },
                )
            }
        }
        item(key = "category-add") {
            OutlinedButton(
                onClick = onClickCreate,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(top = 4.dp, bottom = 24.dp),
                shape = com.shinku.reader.presentation.core.theme.SanctuaryShapes.medium,
            ) {
                Icon(Icons.Outlined.Add, contentDescription = null)
                Text(stringResource(MR.strings.action_add_category), modifier = Modifier.padding(start = 8.dp))
            }
        }
    }
}

private val Category.key inline get() = "category-$id"
