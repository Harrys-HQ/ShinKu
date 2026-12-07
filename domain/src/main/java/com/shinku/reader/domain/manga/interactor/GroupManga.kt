package com.shinku.reader.domain.manga.interactor

import com.shinku.reader.domain.manga.repository.MergeGroupRepository

class GroupManga(
    private val repository: MergeGroupRepository,
) {
    suspend fun await(mangaId1: Long, mangaId2: Long) {
        if (mangaId1 == mangaId2) return

        repository.groupManga(mangaId1, mangaId2)
    }
}
