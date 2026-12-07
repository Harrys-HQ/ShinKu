package com.shinku.reader.domain.manga.interactor

import com.shinku.reader.domain.manga.repository.MergeGroupRepository

class DeleteMergeGroupMember(
    private val repository: MergeGroupRepository,
) {
    suspend fun await(mangaId: Long) {
        repository.removeMember(mangaId)
    }
}
