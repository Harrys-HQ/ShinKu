package com.shinku.reader.data.backup.restore.restorers

import com.shinku.reader.data.backup.models.BackupCategory
import com.shinku.reader.data.DatabaseHandler
import com.shinku.reader.domain.category.interactor.GetCategories
import com.shinku.reader.domain.category.model.CategoryUpdateCadence
import com.shinku.reader.domain.library.service.LibraryPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class CategoriesRestorer(
    private val handler: DatabaseHandler = Injekt.get(),
    private val getCategories: GetCategories = Injekt.get(),
    private val libraryPreferences: LibraryPreferences = Injekt.get(),
) {

    suspend operator fun invoke(backupCategories: List<BackupCategory>) {
        if (backupCategories.isNotEmpty()) {
            val dbCategories = getCategories.await()
            val dbCategoriesByName = dbCategories.associateBy { it.name }.toMutableMap()
            var nextOrder = dbCategories.maxOfOrNull { it.order }?.plus(1) ?: 0

            handler.await(inTransaction = true) {
                backupCategories.sortedBy { it.order }.forEach {
                    val dbCategory = dbCategoriesByName[it.name]
                    val order = dbCategory?.order ?: nextOrder++
                    val id = dbCategory?.id ?: run {
                        categoriesQueries.insert(it.name, order, it.flags)
                        categoriesQueries.selectLastInsertedRowId().executeAsOne()
                    }
                    if (it.updateCadence != null) {
                        categoriesQueries.update(
                            name = null,
                            order = null,
                            flags = null,
                            updateCadence = CategoryUpdateCadence.fromStoredValue(requireNotNull(it.updateCadence)).storedValue,
                            categoryId = id,
                        )
                    }
                    dbCategoriesByName[it.name] = dbCategory ?: it.toCategory(id).copy(order = order)
                }
                val links = backupCategories.mapNotNull { category ->
                    val name = category.parentCategoryName ?: return@mapNotNull null
                    val child = dbCategoriesByName.getValue(category.name)
                    val parent = dbCategoriesByName[name]
                    if (name.isNotEmpty() && parent == null) return@mapNotNull null
                    child.id to parent?.id?.takeIf { name.isNotEmpty() }
                }
                // Detach explicit roots before restoring child relationships into an existing library.
                links.sortedBy { it.second != null }.forEach { (child, parent) ->
                    categoriesQueries.setParent(parentId = parent, categoryId = child)
                }
            }

            libraryPreferences.categorizedDisplaySettings().set(
                dbCategoriesByName.values
                    .distinctBy { it.flags }
                    .size > 1,
            )
        }
    }
}
