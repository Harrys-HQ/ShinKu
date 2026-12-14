package com.shinku.reader.domain.manga.interactor

import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.manga.model.MangaWithChapterCount
import com.shinku.reader.domain.manga.repository.MangaRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class GetDuplicateLibraryMangaTest {

    private val mangaRepository = mockk<MangaRepository>()
    private val interactor = GetDuplicateLibraryManga(mangaRepository)

    @Test
    fun `forwards id, title, and author to repository`() = runTest {
        val manga = Manga.create().copy(
            id = 42L,
            ogTitle = "Berserk",
            ogAuthor = "Kentaro Miura",
            favorite = false,
        )
        val expected = listOf(
            MangaWithChapterCount(
                manga = manga.copy(id = 7L),
                chapterCount = 364L,
            ),
        )
        coEvery {
            mangaRepository.getDuplicateLibraryManga(
                id = 42L,
                title = "Berserk",
                author = "Kentaro Miura",
            )
        } returns expected

        val result = interactor(manga)

        assertEquals(expected, result)
        coVerify(exactly = 1) {
            mangaRepository.getDuplicateLibraryManga(
                id = 42L,
                title = "Berserk",
                author = "Kentaro Miura",
            )
        }
    }
}
