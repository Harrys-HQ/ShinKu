package com.shinku.reader.ui.library

import androidx.compose.runtime.Immutable
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import com.shinku.reader.core.common.util.lang.launchIO
import com.shinku.reader.domain.library.model.LibraryManga
import com.shinku.reader.domain.manga.interactor.DeleteMergeGroupMember
import com.shinku.reader.domain.manga.interactor.GetLibraryManga
import com.shinku.reader.domain.manga.interactor.GetMergeGroupMemberships
import com.shinku.reader.domain.manga.interactor.GroupManga
import com.shinku.reader.domain.manga.model.MergeGroupDisplay
import com.shinku.reader.domain.manga.repository.MergeGroupRepository
import com.shinku.reader.domain.source.service.SourceManager
import com.shinku.reader.exh.source.ShinKuPreferences
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

@Immutable
data class ActiveMergeGroupUi(
    val groupId: Long,
    val members: ImmutableList<LibraryManga>,
    val display: MergeGroupDisplay? = null,
) {
    val title: String? get() = display?.title ?: members.firstOrNull()?.manga?.title
    val cover: LibraryManga? get() = members.firstOrNull { it.id == display?.coverMangaId } ?: members.firstOrNull()
}

class LibraryManagementScreenModel(
    private val getLibraryManga: GetLibraryManga = Injekt.get(),
    private val getMergeGroupMemberships: GetMergeGroupMemberships = Injekt.get(),
    private val groupManga: GroupManga = Injekt.get(),
    private val deleteMergeGroupMember: DeleteMergeGroupMember = Injekt.get(),
    private val sourceManager: SourceManager = Injekt.get(),
    private val shinkuPreferences: ShinKuPreferences = Injekt.get(),
    private val mergeGroups: MergeGroupRepository = Injekt.get(),
) : StateScreenModel<LibraryManagementScreenModel.State>(State()) {

    private data class BaseManagementSnapshot(
        val scanResult: DuplicateScanResult,
        val rawActiveGroups: List<Pair<Long, ImmutableList<LibraryManga>>>,
        val unavailableSourceEntries: ImmutableList<LibraryManga>,
    )

    init {
        screenModelScope.launchIO {
            val baseFlow = combine(
                getLibraryManga.subscribe(),
                getMergeGroupMemberships.subscribe(),
                shinkuPreferences.mangaManualUnmerges().changes(),
            ) { libraryList, memberships, manualUnmerges ->
                val uniqueLibrary = libraryList.distinctBy { it.id }
                val libraryById = uniqueLibrary.associateBy { it.id }

                val scanResult = LibraryDuplicateScanner
                    .scanOffThread(uniqueLibrary, memberships, manualUnmerges)

                val rawActiveGroups = memberships.entries
                    .groupBy({ it.value }, { it.key })
                    .mapNotNull { (groupId, memberIds) ->
                        val members = memberIds.mapNotNull { libraryById[it] }
                            .toImmutableList()
                        if (members.size < 2) null else groupId to members
                    }

                val unavailableSourceEntries = uniqueLibrary
                    .filter { sourceManager.get(it.manga.source) == null }
                    .sortedBy { it.manga.title.lowercase() }
                    .toImmutableList()

                BaseManagementSnapshot(
                    scanResult = scanResult,
                    rawActiveGroups = rawActiveGroups,
                    unavailableSourceEntries = unavailableSourceEntries,
                )
            }

            combine(
                baseFlow,
                mergeGroups.subscribeDisplays(),
            ) { snapshot, displays ->
                val activeGroups = snapshot.rawActiveGroups
                    .map { (groupId, members) -> ActiveMergeGroupUi(groupId, members, displays[groupId]) }
                    .sortedBy { it.title?.lowercase().orEmpty() }
                    .toImmutableList()

                Triple(
                    snapshot.scanResult,
                    activeGroups,
                    snapshot.unavailableSourceEntries,
                )
            }.collectLatest { (scanResult, activeGroups, unavailable) ->
                mutableState.update { current ->
                    current.copy(
                        isLoading = false,
                        duplicateGroups = scanResult.duplicateGroups,
                        ignoredDuplicateCount = scanResult.ignoredDuplicateCount,
                        activeMergeGroups = activeGroups,
                        unavailableSourceEntries = unavailable,
                    )
                }
            }
        }
    }

    fun getSourceName(sourceId: Long): String {
        return sourceManager.getOrStub(sourceId).name
    }

    fun groupDuplicates(group: DuplicateMangaGroup) {
        val entries = group.entries
        if (entries.size < 2) return
        val primary = entries.first()
        screenModelScope.launchIO {
            entries.drop(1).forEach { candidate ->
                groupManga.await(primary.id, candidate.id)
            }
        }
    }

    fun ignoreDuplicateGroup(group: DuplicateMangaGroup) {
        if (group.entries.size < 2) return
        screenModelScope.launchIO {
            shinkuPreferences.addManualUnmerges(group.entries.map { it.manga })
        }
    }

    fun requestRemoveFromMergeGroup(manga: LibraryManga) {
        mutableState.update { it.copy(dialog = Dialog.ConfirmRemoveMember(manga)) }
    }

    fun editGroupDisplay(group: ActiveMergeGroupUi) {
        mutableState.update { it.copy(dialog = Dialog.EditGroupDisplay(group)) }
    }

    fun saveGroupDisplay(groupId: Long, title: String, coverMangaId: Long?) {
        dismissDialog()
        screenModelScope.launchIO {
            mergeGroups.setDisplay(groupId, MergeGroupDisplay(title, coverMangaId))
        }
    }

    fun confirmRemoveFromMergeGroup(mangaId: Long) {
        dismissDialog()
        screenModelScope.launchIO {
            deleteMergeGroupMember.await(mangaId)
        }
    }

    fun requestResetIgnored() {
        val count = state.value.ignoredDuplicateCount
        if (count <= 0) return
        mutableState.update { it.copy(dialog = Dialog.ConfirmResetIgnored(count)) }
    }

    fun confirmResetIgnored() {
        dismissDialog()
        screenModelScope.launchIO {
            shinkuPreferences.clearManualUnmerges()
        }
    }

    fun dismissDialog() {
        mutableState.update { it.copy(dialog = null) }
    }

    sealed interface Dialog {
        data class EditGroupDisplay(val group: ActiveMergeGroupUi) : Dialog
        data class ConfirmRemoveMember(val manga: LibraryManga) : Dialog
        data class ConfirmResetIgnored(val count: Int) : Dialog
    }

    @Immutable
    data class State(
        val isLoading: Boolean = true,
        val duplicateGroups: ImmutableList<DuplicateMangaGroup> = persistentListOf(),
        val ignoredDuplicateCount: Int = 0,
        val activeMergeGroups: ImmutableList<ActiveMergeGroupUi> = persistentListOf(),
        val unavailableSourceEntries: ImmutableList<LibraryManga> = persistentListOf(),
        val dialog: Dialog? = null,
    )
}
