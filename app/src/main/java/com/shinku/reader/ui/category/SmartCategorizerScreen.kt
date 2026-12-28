package com.shinku.reader.ui.category

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.shinku.reader.core.common.i18n.stringResource
import com.shinku.reader.core.common.util.lang.launchIO
import com.shinku.reader.data.category.SmartCategorizerJob
import com.shinku.reader.domain.category.interactor.AiCustomCategorizer
import com.shinku.reader.domain.category.interactor.GetCategories
import com.shinku.reader.domain.category.model.Category
import com.shinku.reader.domain.source.interactor.ReaderTranslationDeclined
import com.shinku.reader.i18n.MR
import com.shinku.reader.presentation.category.SmartCategorizerContent
import com.shinku.reader.presentation.components.RemoteAiConsent
import com.shinku.reader.presentation.components.RemoteAiConsentDialog
import com.shinku.reader.presentation.util.Screen
import com.shinku.reader.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class SmartCategorizerScreen : Screen() {

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val screenModel = rememberScreenModel { SmartCategorizerScreenModel() }
        val state by screenModel.state.collectAsState()

        SmartCategorizerContent(
            state = state,
            onNavigateUp = navigator::pop,
            onOpenCategories = { navigator.push(CategoryScreen()) },
            onSelectMode = screenModel::selectMode,
            onToggleCategory = screenModel::toggleCategory,
            onSelectAllCategories = screenModel::selectAllCategories,
            onClearCategories = screenModel::clearSelectedCategories,
            onSelectScope = screenModel::setScope,
            onSelectApplyMode = screenModel::setApplyMode,
            onRunAiPreview = screenModel::runAiPreview,
            onToggleApproval = screenModel::toggleApproval,
            onApplyPreview = {
                screenModel.applyPreview { count ->
                    context.toast(context.stringResource(MR.strings.smart_categorizer_applied_count, count))
                }
            },
            onDiscardPreview = screenModel::clearPreview,
            onUndoLastApply = {
                screenModel.undoLastApply {
                    context.toast(MR.strings.smart_categorizer_undone)
                }
            },
            onRunStatusOrganizer = {
                SmartCategorizerJob.startNow(context)
                context.toast(MR.strings.smart_categorizer_status_started)
            },
        )

        RemoteAiConsentDialog(screenModel.remoteAiConsent)
    }
}

internal class SmartCategorizerScreenModel(
    private val getCategories: GetCategories = Injekt.get(),
    private val aiCustomCategorizer: AiCustomCategorizer = Injekt.get(),
) : StateScreenModel<SmartCategorizerScreenModel.State>(State()) {

    enum class Mode {
        AI_CUSTOM,
        STATUS_ORGANIZER,
    }

    data class State(
        val mode: Mode = Mode.AI_CUSTOM,
        val isLoading: Boolean = true,
        val isAiConfigured: Boolean = false,
        val categories: List<Category> = emptyList(),
        val selectedCategoryIds: Set<Long> = emptySet(),
        val scope: AiCustomCategorizer.Scope = AiCustomCategorizer.Scope.OUTSIDE_SELECTED,
        val applyMode: AiCustomCategorizer.ApplyMode = AiCustomCategorizer.ApplyMode.ADD_TO_EXISTING,
        val isRunning: Boolean = false,
        val batchProgress: Pair<Int, Int>? = null,
        val preview: AiCustomCategorizer.PreviewResult? = null,
        val approvedKeys: Set<Pair<Long, Long>> = emptySet(),
        val undoSnapshot: AiCustomCategorizer.UndoSnapshot? = null,
        val errorMessage: String? = null,
    )

    internal val remoteAiConsent = RemoteAiConsent()
    private var initializedSelection = false

    init {
        screenModelScope.launchIO {
            val aiConfigured = aiCustomCategorizer.isAiConfigured()
            mutableState.update { it.copy(isAiConfigured = aiConfigured) }
            getCategories.subscribe().collectLatest { allCategories ->
                val userCategories = allCategories.filter { !it.isSystemCategory && !it.isSmartCategory }
                val validIds = userCategories.map { it.id }.toSet()
                mutableState.update { current ->
                    val nextSelected = if (!initializedSelection) {
                        initializedSelection = true
                        val nonStatusIds = userCategories
                            .filterNot { it.name.trim().lowercase() in DEFAULT_STATUS_NAMES }
                            .map { it.id }
                            .toSet()
                        nonStatusIds.ifEmpty { validIds }
                    } else {
                        current.selectedCategoryIds.intersect(validIds)
                    }
                    current.copy(
                        isLoading = false,
                        categories = userCategories,
                        selectedCategoryIds = nextSelected,
                    )
                }
            }
        }
    }

    fun selectMode(mode: Mode) {
        mutableState.update { it.copy(mode = mode, errorMessage = null) }
    }

    fun toggleCategory(categoryId: Long) {
        mutableState.update { current ->
            val next = if (categoryId in current.selectedCategoryIds) {
                current.selectedCategoryIds - categoryId
            } else {
                current.selectedCategoryIds + categoryId
            }
            current.copy(selectedCategoryIds = next, errorMessage = null)
        }
    }

    fun selectAllCategories() {
        mutableState.update { current ->
            current.copy(selectedCategoryIds = current.categories.map { it.id }.toSet(), errorMessage = null)
        }
    }

    fun clearSelectedCategories() {
        mutableState.update { it.copy(selectedCategoryIds = emptySet(), errorMessage = null) }
    }

    fun setScope(scope: AiCustomCategorizer.Scope) {
        mutableState.update { it.copy(scope = scope) }
    }

    fun setApplyMode(applyMode: AiCustomCategorizer.ApplyMode) {
        mutableState.update { it.copy(applyMode = applyMode) }
    }

    fun runAiPreview() {
        val snapshot = state.value
        if (snapshot.isRunning || snapshot.selectedCategoryIds.isEmpty()) return

        mutableState.update {
            it.copy(
                isRunning = true,
                batchProgress = null,
                preview = null,
                approvedKeys = emptySet(),
                errorMessage = null,
            )
        }

        screenModelScope.launchIO {
            try {
                val result = aiCustomCategorizer.preview(
                    selectedCategoryIds = snapshot.selectedCategoryIds,
                    scope = snapshot.scope,
                    authorize = { destination, prompt ->
                        remoteAiConsent.authorize(destination, prompt, MR.strings.remote_ai_categorizer_title)
                    },
                    onBatchProgress = { current, total ->
                        mutableState.update { it.copy(batchProgress = current to total) }
                    },
                )
                val allKeys = result.assignments
                    .flatMap { assignment -> assignment.categoryIds.map { catId -> assignment.mangaId to catId } }
                    .toSet()
                mutableState.update {
                    it.copy(
                        isRunning = false,
                        batchProgress = null,
                        preview = result,
                        approvedKeys = allKeys,
                    )
                }
            } catch (_: ReaderTranslationDeclined) {
                mutableState.update { it.copy(isRunning = false, batchProgress = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(
                        isRunning = false,
                        batchProgress = null,
                        errorMessage = e.message ?: "AI categorization failed",
                    )
                }
            }
        }
    }

    fun toggleApproval(mangaId: Long, categoryId: Long) {
        mutableState.update { current ->
            val key = mangaId to categoryId
            val next = if (key in current.approvedKeys) {
                current.approvedKeys - key
            } else {
                current.approvedKeys + key
            }
            current.copy(approvedKeys = next)
        }
    }

    fun applyPreview(onApplied: (Int) -> Unit) {
        val snapshot = state.value
        val preview = snapshot.preview ?: return
        if (snapshot.isRunning) return

        val approvedByManga = preview.assignments.mapNotNull { assignment ->
            val approvedCats = assignment.categoryIds.filter { (assignment.mangaId to it) in snapshot.approvedKeys }
            if (approvedCats.isEmpty()) null else assignment.mangaId to approvedCats
        }.toMap()

        if (approvedByManga.isEmpty()) return

        mutableState.update { it.copy(isRunning = true, errorMessage = null) }
        screenModelScope.launchIO {
            try {
                val undo = aiCustomCategorizer.apply(
                    approvedAssignments = approvedByManga,
                    selectedCategoryIds = snapshot.selectedCategoryIds,
                    applyMode = snapshot.applyMode,
                )
                mutableState.update {
                    it.copy(
                        isRunning = false,
                        preview = null,
                        approvedKeys = emptySet(),
                        undoSnapshot = undo.takeIf { snap -> snap.previousCategoriesByMangaId.isNotEmpty() },
                    )
                }
                onApplied(undo.previousCategoriesByMangaId.size)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(isRunning = false, errorMessage = e.message) }
            }
        }
    }

    fun clearPreview() {
        mutableState.update { it.copy(preview = null, approvedKeys = emptySet(), errorMessage = null) }
    }

    fun undoLastApply(onUndone: () -> Unit) {
        val snapshot = state.value
        val undoSnapshot = snapshot.undoSnapshot ?: return
        if (snapshot.isRunning) return

        mutableState.update { it.copy(isRunning = true, errorMessage = null) }
        screenModelScope.launchIO {
            try {
                aiCustomCategorizer.undo(undoSnapshot)
                mutableState.update { it.copy(isRunning = false, undoSnapshot = null) }
                onUndone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(isRunning = false, errorMessage = e.message) }
            }
        }
    }

    companion object {
        private val DEFAULT_STATUS_NAMES = setOf("library", "reading", "queue", "finished", "dropped")
    }
}
