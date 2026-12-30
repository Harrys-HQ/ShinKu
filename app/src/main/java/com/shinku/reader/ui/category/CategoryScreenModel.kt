package com.shinku.reader.ui.category

import androidx.compose.runtime.Immutable
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import com.shinku.reader.domain.category.interactor.CreateCategoryWithName
import com.shinku.reader.domain.category.interactor.DeleteCategory
import com.shinku.reader.domain.category.interactor.GetCategories
import com.shinku.reader.domain.category.interactor.RenameCategory
import com.shinku.reader.domain.category.interactor.ReorderCategory
import com.shinku.reader.domain.category.interactor.SetMangaCategories
import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.category.model.CategoryUpdate
import com.shinku.reader.domain.category.repository.CategoryRepository
import com.shinku.reader.domain.manga.interactor.GetLibraryManga
import com.shinku.reader.i18n.MR
import dev.icerock.moko.resources.StringResource
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableMap
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class CategoryScreenModel(
    private val getCategories: GetCategories = Injekt.get(),
    private val createCategoryWithName: CreateCategoryWithName = Injekt.get(),
    private val deleteCategory: DeleteCategory = Injekt.get(),
    private val reorderCategory: ReorderCategory = Injekt.get(),
    private val renameCategory: RenameCategory = Injekt.get(),
    private val categoryRepository: CategoryRepository = Injekt.get(),
    private val getLibraryManga: GetLibraryManga = Injekt.get(),
    private val setMangaCategories: SetMangaCategories = Injekt.get(),
) : StateScreenModel<CategoryScreenState>(CategoryScreenState.Loading) {

    private data class DeletedCategoriesSnapshot(
        val categories: List<Category>,
        val mangaMemberships: Map<Long, List<Long>>,
    )

    private var lastDeletedSnapshot: DeletedCategoriesSnapshot? = null

    private val _events: Channel<CategoryEvent> = Channel()
    val events = _events.receiveAsFlow()

    init {
        screenModelScope.launch {
            combine(getCategories.subscribe(), getCategories.subscribeLibraryCounts()) { categories, counts -> categories to counts }
                .collectLatest { (categories, counts) ->
                    mutableState.update { previous ->
                        val visibleCategories = categories
                            .filterNot(Category::isSystemCategory)
                            .toImmutableList()
                        val validIds = visibleCategories.map { it.id }.toHashSet()
                        val prevSuccess = previous as? CategoryScreenState.Success
                        CategoryScreenState.Success(
                            categories = visibleCategories,
                            titleCounts = counts.toImmutableMap(),
                            dialog = prevSuccess?.dialog,
                            selectedIds = prevSuccess?.selectedIds?.filter { it in validIds }?.toImmutableSet()
                                ?: persistentSetOf(),
                        )
                    }
                }
        }
    }

    fun createCategory(name: String) {
        screenModelScope.launch {
            when (createCategoryWithName.await(name)) {
                is CreateCategoryWithName.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun deleteCategory(categoryId: Long) {
        screenModelScope.launch {
            when (deleteCategory.await(categoryId = categoryId)) {
                is DeleteCategory.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun changeOrder(category: Category, newIndex: Int) {
        screenModelScope.launch {
            when (reorderCategory.await(category, newIndex)) {
                is ReorderCategory.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun renameCategory(category: Category, name: String) {
        screenModelScope.launch {
            when (renameCategory.await(category, name)) {
                is RenameCategory.Result.InternalError -> _events.send(CategoryEvent.InternalError)
                else -> {}
            }
        }
    }

    fun setParent(category: Category, parentId: Long?) {
        dismissDialog()
        screenModelScope.launch {
            try {
                if (!categoryRepository.setParent(category.id, parentId)) _events.send(CategoryEvent.InternalError)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _events.send(CategoryEvent.InternalError)
            }
        }
    }

    fun sortCategories(mode: CategorySortMode) {
        val current = (state.value as? CategoryScreenState.Success)?.categories ?: return
        val sorted = CategorySortHelper.sortCategories(current, mode)
        screenModelScope.launch {
            try {
                val updates = sorted.mapIndexed { idx, cat ->
                    CategoryUpdate(id = cat.id, order = idx.toLong())
                }
                categoryRepository.updatePartial(updates)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _events.send(CategoryEvent.InternalError)
            }
        }
    }

    fun toggleSelection(categoryId: Long) {
        mutableState.update { current ->
            if (current !is CategoryScreenState.Success) return@update current
            val next = if (categoryId in current.selectedIds) {
                current.selectedIds - categoryId
            } else {
                current.selectedIds + categoryId
            }
            current.copy(selectedIds = next.toImmutableSet())
        }
    }

    fun selectAll() {
        mutableState.update { current ->
            if (current !is CategoryScreenState.Success) return@update current
            current.copy(selectedIds = current.categories.map { it.id }.toImmutableSet())
        }
    }

    fun clearSelection() {
        mutableState.update { current ->
            if (current !is CategoryScreenState.Success) return@update current
            current.copy(selectedIds = persistentSetOf())
        }
    }

    fun deleteSelectedCategories() {
        val success = state.value as? CategoryScreenState.Success ?: return
        val selectedIds = success.selectedIds
        if (selectedIds.isEmpty()) return

        dismissDialog()
        screenModelScope.launch {
            try {
                val deletedList = success.categories.filter { it.id in selectedIds }
                val memberships = getLibraryManga.await()
                    .filter { manga -> manga.categories.any { it in selectedIds } }
                    .associate { it.id to it.categories }

                lastDeletedSnapshot = DeletedCategoriesSnapshot(
                    categories = deletedList,
                    mangaMemberships = memberships,
                )

                for (id in selectedIds) {
                    deleteCategory.await(categoryId = id)
                }
                clearSelection()
                _events.send(CategoryEvent.CategoriesDeleted(deletedList.size))
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _events.send(CategoryEvent.InternalError)
            }
        }
    }

    fun undoLastDelete() {
        val snapshot = lastDeletedSnapshot ?: return
        lastDeletedSnapshot = null
        screenModelScope.launch {
            try {
                val idMap = mutableMapOf<Long, Long>()
                for (category in snapshot.categories) {
                    val newId = categoryRepository.insert(category.copy(parentId = null))
                    idMap[category.id] = newId
                }
                for (category in snapshot.categories) {
                    val oldParentId = category.parentId ?: continue
                    val newId = idMap[category.id] ?: continue
                    val resolvedParent = idMap[oldParentId] ?: oldParentId
                    categoryRepository.setParent(newId, resolvedParent)
                }
                for ((mangaId, oldCategories) in snapshot.mangaMemberships) {
                    val restoredIds = oldCategories.map { idMap[it] ?: it }.distinct()
                    setMangaCategories.await(mangaId, restoredIds)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _events.send(CategoryEvent.InternalError)
            }
        }
    }

    fun showDialog(dialog: CategoryDialog) {
        mutableState.update {
            when (it) {
                CategoryScreenState.Loading -> it
                is CategoryScreenState.Success -> it.copy(dialog = dialog)
            }
        }
    }

    fun dismissDialog() {
        mutableState.update {
            when (it) {
                CategoryScreenState.Loading -> it
                is CategoryScreenState.Success -> it.copy(dialog = null)
            }
        }
    }
}

sealed interface CategoryDialog {
    data object Create : CategoryDialog
    data class Rename(val category: Category) : CategoryDialog
    data class Delete(val category: Category) : CategoryDialog
    data class BulkDelete(val count: Int) : CategoryDialog
    data class SetParent(val category: Category) : CategoryDialog
}

sealed interface CategoryEvent {
    sealed class LocalizedMessage(val stringRes: StringResource) : CategoryEvent
    data object InternalError : LocalizedMessage(MR.strings.internal_error)
    data class CategoriesDeleted(val count: Int) : CategoryEvent
}

sealed interface CategoryScreenState {

    @Immutable
    data object Loading : CategoryScreenState

    @Immutable
    data class Success(
        val categories: ImmutableList<Category>,
        val dialog: CategoryDialog? = null,
        val titleCounts: ImmutableMap<Long, Long> = persistentMapOf(),
        val selectedIds: ImmutableSet<Long> = persistentSetOf(),
    ) : CategoryScreenState {

        val isEmpty: Boolean
            get() = categories.isEmpty()
    }
}
