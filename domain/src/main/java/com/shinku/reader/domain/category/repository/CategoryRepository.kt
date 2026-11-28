package com.shinku.reader.domain.category.repository

import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.category.model.CategoryUpdate
import kotlinx.coroutines.flow.Flow

interface CategoryRepository {
    suspend fun setParent(categoryId: Long, parentId: Long?): Boolean

    suspend fun get(id: Long): Category?

    suspend fun getAll(): List<Category>

    fun getAllAsFlow(): Flow<List<Category>>

    fun getLibraryCountsAsFlow(): Flow<Map<Long, Long>>

    suspend fun getCategoriesByMangaId(mangaId: Long): List<Category>

    fun getCategoriesByMangaIdAsFlow(mangaId: Long): Flow<List<Category>>

    // SY -->
    suspend fun insert(category: Category): Long
    // SY <--

    suspend fun updatePartial(update: CategoryUpdate)

    suspend fun updatePartial(updates: List<CategoryUpdate>)

    suspend fun updateAllFlags(flags: Long?)

    suspend fun delete(categoryId: Long)
}
