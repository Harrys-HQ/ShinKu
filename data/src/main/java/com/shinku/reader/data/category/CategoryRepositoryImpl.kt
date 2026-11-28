package com.shinku.reader.data.category

import com.shinku.reader.data.Database
import com.shinku.reader.data.DatabaseHandler
import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.category.model.CategoryUpdate
import com.shinku.reader.domain.category.model.CategoryUpdateCadence
import com.shinku.reader.domain.category.repository.CategoryRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class CategoryRepositoryImpl(
    private val handler: DatabaseHandler,
) : CategoryRepository {

    override suspend fun setParent(categoryId: Long, parentId: Long?): Boolean =
        handler.await(inTransaction = true) {
            categoriesQueries.setParent(parentId = parentId, categoryId = categoryId)
            val category = categoriesQueries.getCategory(categoryId).executeAsOneOrNull()
            category != null && category.parent_id == parentId
        }

    override suspend fun get(id: Long): Category? {
        return handler.awaitOneOrNull { categoriesQueries.getCategory(id, CategoryMapper::mapCategory) }
    }

    override suspend fun getAll(): List<Category> {
        return handler.awaitList { categoriesQueries.getCategories(CategoryMapper::mapCategory) }
    }

    override fun getAllAsFlow(): Flow<List<Category>> {
        return handler.subscribeToList { categoriesQueries.getCategories(CategoryMapper::mapCategory) }
    }

    override fun getLibraryCountsAsFlow(): Flow<Map<Long, Long>> {
        return handler.subscribeToList { categoriesQueries.getLibraryCounts { id, count -> id to count } }
            .map { it.toMap() }
    }

    override suspend fun getCategoriesByMangaId(mangaId: Long): List<Category> {
        return handler.awaitList {
            categoriesQueries.getCategoriesByMangaId(mangaId, CategoryMapper::mapCategory)
        }
    }

    override fun getCategoriesByMangaIdAsFlow(mangaId: Long): Flow<List<Category>> {
        return handler.subscribeToList {
            categoriesQueries.getCategoriesByMangaId(mangaId, CategoryMapper::mapCategory)
        }
    }

    // SY -->
    override suspend fun insert(category: Category): Long {
        return handler.awaitOneExecutable(true) {
            categoriesQueries.insert(
                name = category.name,
                order = category.order,
                flags = category.flags,
            )
            if (category.updateCadence != CategoryUpdateCadence.GLOBAL) {
                val id = categoriesQueries.selectLastInsertedRowId().executeAsOne()
                updatePartialBlocking(CategoryUpdate(id, updateCadence = category.updateCadence))
            }
            categoriesQueries.selectLastInsertedRowId()
        }
    }
    // SY <--

    override suspend fun updatePartial(update: CategoryUpdate) {
        handler.await {
            updatePartialBlocking(update)
        }
    }

    override suspend fun updatePartial(updates: List<CategoryUpdate>) {
        handler.await(inTransaction = true) {
            for (update in updates) {
                updatePartialBlocking(update)
            }
        }
    }

    private fun Database.updatePartialBlocking(update: CategoryUpdate) {
        categoriesQueries.update(
            name = update.name,
            order = update.order,
            flags = update.flags,
            updateCadence = update.updateCadence?.storedValue,
            categoryId = update.id,
        )
    }

    override suspend fun updateAllFlags(flags: Long?) {
        handler.await {
            categoriesQueries.updateAllFlags(flags)
        }
    }

    override suspend fun delete(categoryId: Long) {
        handler.await {
            categoriesQueries.delete(
                categoryId = categoryId,
            )
        }
    }
}
