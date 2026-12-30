package com.shinku.reader.ui.category

import com.shinku.reader.domain.category.model.Category
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class CategorySortHelperTest {

    private fun cat(id: Long, name: String, parentId: Long? = null) = Category(
        id = id,
        name = name,
        order = id,
        flags = 0L,
        parentId = parentId,
    )

    @Test
    fun `sortCategories sorts top-level and keeps children grouped`() {
        val input = listOf(
            cat(1, "Manga"),
            cat(2, "Action", parentId = 1),
            cat(3, "Anime"),
            cat(4, "Romance", parentId = 1),
        )

        val asc = CategorySortHelper.sortCategories(input, CategorySortMode.NAME_ASC)
        assertEquals(listOf("Anime", "Manga", "Action", "Romance"), asc.map { it.name })

        val desc = CategorySortHelper.sortCategories(input, CategorySortMode.NAME_DESC)
        assertEquals(listOf("Manga", "Romance", "Action", "Anime"), desc.map { it.name })
    }

    @Test
    fun `sortCategories supports newest and oldest by id`() {
        val input = listOf(cat(10, "Old"), cat(30, "New"), cat(20, "Mid"))

        val newest = CategorySortHelper.sortCategories(input, CategorySortMode.NEWEST_FIRST)
        assertEquals(listOf(30L, 20L, 10L), newest.map { it.id })

        val oldest = CategorySortHelper.sortCategories(input, CategorySortMode.OLDEST_FIRST)
        assertEquals(listOf(10L, 20L, 30L), oldest.map { it.id })
    }
}
