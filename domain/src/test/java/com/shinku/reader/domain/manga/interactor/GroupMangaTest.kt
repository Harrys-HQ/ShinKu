package com.shinku.reader.domain.manga.interactor

import com.shinku.reader.domain.manga.repository.MergeGroupRepository
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Test

class GroupMangaTest {

    private val repository = mockk<MergeGroupRepository>(relaxed = true)
    private val groupManga = GroupManga(repository)

    @Test
    fun `same manga id does nothing`() = runTest {
        groupManga.await(10L, 10L)
        coVerify(exactly = 0) { repository.groupManga(any(), any()) }
    }

    @Test
    fun `distinct manga are grouped in the supplied order`() = runTest {
        groupManga.await(10L, 20L)
        coVerify(exactly = 1) { repository.groupManga(10L, 20L) }
    }
}
