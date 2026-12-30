package com.shinku.reader.ui.category

import com.shinku.reader.domain.category.model.Category

enum class CategorySortMode {
    NAME_ASC,
    NAME_DESC,
    NEWEST_FIRST,
    OLDEST_FIRST,
}

object CategorySortHelper {

    fun sortCategories(categories: List<Category>, mode: CategorySortMode): List<Category> {
        if (categories.size <= 1) return categories

        val comparator = when (mode) {
            CategorySortMode.NAME_ASC -> compareBy<Category> { it.name.lowercase() }.thenBy { it.id }
            CategorySortMode.NAME_DESC -> compareByDescending<Category> { it.name.lowercase() }.thenBy { it.id }
            CategorySortMode.NEWEST_FIRST -> compareByDescending<Category> { it.id }
            CategorySortMode.OLDEST_FIRST -> compareBy<Category> { it.id }
        }

        val idSet = categories.map { it.id }.toHashSet()
        val childrenByParent = categories
            .filter { it.parentId != null && it.parentId in idSet }
            .groupBy { it.parentId!! }
        val topLevel = categories
            .filter { it.parentId == null || it.parentId !in idSet }
            .sortedWith(comparator)

        val result = ArrayList<Category>(categories.size)
        for (parent in topLevel) {
            result.add(parent)
            childrenByParent[parent.id]
                ?.sortedWith(comparator)
                ?.let(result::addAll)
        }
        return result
    }
}
