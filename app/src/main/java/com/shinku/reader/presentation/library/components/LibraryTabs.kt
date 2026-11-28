package com.shinku.reader.presentation.library.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.presentation.category.visualName
import kotlinx.collections.immutable.ImmutableList

@Composable
internal fun LibraryTabs(
    categories: ImmutableList<Category>,
    pagerState: PagerState,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
) {
    val currentPageIndex = pagerState.currentPage.coerceAtMost(categories.lastIndex)
    val visibleIds = remember(categories) { categories.mapTo(hashSetOf()) { it.id } }
    val current = categories.getOrNull(currentPageIndex) ?: return
    val rootId = current.parentId?.takeIf { it in visibleIds } ?: current.id
    val roots = remember(categories) {
        categories.withIndex().filter { it.value.parentId !in visibleIds }
    }
    val children = remember(categories, rootId) {
        categories.withIndex().filter { it.value.parentId == rootId }
    }
    Column {
        LibraryTabRow(roots, rootId, getItemCountForCategory, onTabItemClick)
        if (children.isNotEmpty()) {
            LibraryTabRow(children, current.id, getItemCountForCategory, onTabItemClick)
        }
    }
}

@Composable
private fun LibraryTabRow(
    categories: List<IndexedValue<Category>>,
    selectedId: Long,
    getItemCountForCategory: (Category) -> Int?,
    onTabItemClick: (Int) -> Unit,
) {
    val scrollState = rememberScrollState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(scrollState)
            .selectableGroup()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        categories.forEach { (index, category) ->
            val isSelected = selectedId == category.id
            val bringIntoViewRequester = remember(category.id) { BringIntoViewRequester() }
            LaunchedEffect(isSelected) {
                if (isSelected) bringIntoViewRequester.bringIntoView()
            }
            val count = getItemCountForCategory(category)
            val tabShape = RoundedCornerShape(12.dp)

            Surface(
                shape = tabShape,
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                },
                contentColor = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                border = if (!isSelected) {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
                } else {
                    null
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .bringIntoViewRequester(bringIntoViewRequester)
                    .clip(tabShape)
                    .selectable(selected = isSelected, role = Role.Tab, onClick = { onTabItemClick(index) }),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = category.visualName,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        ),
                    )
                    if (count != null && count > 0) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.22f)
                            } else {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                            },
                        ) {
                            Text(
                                text = count.toString(),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}
