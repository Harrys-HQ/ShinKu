package com.shinku.reader.domain.manga.repository

import com.shinku.reader.domain.manga.model.MergeGroupDisplay
import kotlinx.coroutines.flow.Flow

interface MergeGroupRepository {
    suspend fun getGroupId(mangaId: Long): Long?
    suspend fun getMemberships(): Map<Long, Long>

    /** Memberships in group and source priority order, keyed by manga ID. */
    fun subscribeMemberships(): Flow<Map<Long, Long>>
    fun subscribeDisplays(): Flow<Map<Long, MergeGroupDisplay>>
    suspend fun setDisplay(groupId: Long, display: MergeGroupDisplay)
    suspend fun groupManga(mangaId1: Long, mangaId2: Long)
    suspend fun removeMember(mangaId: Long)
}
