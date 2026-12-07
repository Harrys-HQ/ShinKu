package com.shinku.reader.data.manga

import com.shinku.reader.data.DatabaseHandler
import com.shinku.reader.domain.manga.model.MergeGroupDisplay
import com.shinku.reader.domain.manga.repository.MergeGroupRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class MergeGroupRepositoryImpl(
    private val handler: DatabaseHandler,
) : MergeGroupRepository {

    override suspend fun getGroupId(mangaId: Long): Long? {
        return handler.awaitOneOrNull { merge_groupQueries.getGroupId(mangaId) }
    }

    override suspend fun getMemberships(): Map<Long, Long> {
        return handler.awaitList { merge_groupQueries.getMemberships() }
            .associate { it.manga_id to it.group_id }
    }

    override fun subscribeMemberships(): Flow<Map<Long, Long>> {
        return handler.subscribeToList { merge_groupQueries.getMemberships() }
            .map { list -> list.associate { it.manga_id to it.group_id } }
    }

    override fun subscribeDisplays(): Flow<Map<Long, MergeGroupDisplay>> =
        handler.subscribeToList { merge_groupQueries.getDisplays() }
            .map { rows -> rows.associate { it._id to MergeGroupDisplay(it.title_override, it.cover_override?.toLongOrNull()) } }

    override suspend fun setDisplay(groupId: Long, display: MergeGroupDisplay) {
        handler.await(inTransaction = true) {
            val coverMangaId = display.coverMangaId?.takeIf {
                merge_groupQueries.getGroupId(it).executeAsOneOrNull() == groupId
            }
            merge_groupQueries.setDisplay(display.title?.trim()?.takeIf { it.isNotEmpty() }, coverMangaId?.toString(), groupId)
        }
    }

    override suspend fun groupManga(mangaId1: Long, mangaId2: Long) {
        if (mangaId1 == mangaId2) return
        handler.await(inTransaction = true) {
            val queries = merge_groupQueries
            val firstGroup = queries.getGroupId(mangaId1).executeAsOneOrNull()
            val secondGroup = queries.getGroupId(mangaId2).executeAsOneOrNull()

            when {
                firstGroup == null && secondGroup == null -> {
                    queries.insertGroup(overrideSourceRanking = false)
                    val groupId = queries.selectLastInsertedRowId().executeAsOne()
                    queries.insertMember(groupId, mangaId1, 0)
                    queries.insertMember(groupId, mangaId2, 1)
                }
                firstGroup == secondGroup -> Unit
                firstGroup == null && secondGroup != null -> {
                    val priority = queries.nextSourcePriority(secondGroup).executeAsOne()
                    queries.insertMember(secondGroup, mangaId1, priority)
                }
                firstGroup != null -> {
                    val priority = queries.nextSourcePriority(firstGroup).executeAsOne()
                    if (secondGroup == null) {
                        queries.insertMember(firstGroup, mangaId2, priority)
                    } else {
                        queries.getMembers(secondGroup).executeAsList().forEachIndexed { index, memberId ->
                            queries.moveMember(firstGroup, priority + index, memberId)
                        }
                        queries.deleteGroup(secondGroup)
                    }
                }
            }
        }
    }

    override suspend fun removeMember(mangaId: Long) {
        handler.await(inTransaction = true) {
            val queries = merge_groupQueries
            val groupId = queries.getGroupId(mangaId).executeAsOneOrNull() ?: return@await
            queries.removeMember(mangaId)
            queries.clearCoverChoice(groupId, mangaId.toString())
            queries.deleteSmallGroup(groupId)
        }
    }
}
