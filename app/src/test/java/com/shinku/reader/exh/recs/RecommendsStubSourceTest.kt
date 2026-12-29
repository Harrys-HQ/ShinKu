package com.shinku.reader.exh.recs

import com.shinku.reader.domain.manga.interactor.NetworkToLocalManga
import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.exh.recs.sources.AniListPagingSource
import com.shinku.reader.exh.recs.sources.MangaUpdatesCommunityPagingSource
import com.shinku.reader.exh.recs.sources.MangaUpdatesSimilarPagingSource
import com.shinku.reader.exh.recs.sources.MyAnimeListPagingSource
import com.shinku.reader.exh.recs.sources.RecommendationPagingSource
import com.shinku.reader.ui.manga.MangaScreenModel
import io.mockk.mockk
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module

class RecommendsStubSourceTest {

    @BeforeEach
    fun setUp() {
        stopKoin()
        startKoin {
            modules(
                module {
                    single { mockk<NetworkToLocalManga>(relaxed = true) }
                },
            )
        }
    }

    @AfterEach
    fun tearDown() {
        stopKoin()
    }

    @Test
    fun `createSources handles null CatalogueSource (StubSource) without crashing`() {
        val manga = Manga.create().copy(id = 1L, ogTitle = "Isekai Yakkyoku", source = 999L)
        val sources = RecommendationPagingSource.createSources(manga, null)

        assertEquals(4, sources.size)
        assertTrue(sources.any { it is AniListPagingSource })
        assertTrue(sources.any { it is MangaUpdatesCommunityPagingSource })
        assertTrue(sources.any { it is MangaUpdatesSimilarPagingSource })
        assertTrue(sources.any { it is MyAnimeListPagingSource })
    }

    @Test
    fun `buildSameSourceFallbackQueries prefers non-generic genres then split authors then generic genre`() {
        val multiAuthor = Manga.create().copy(
            ogTitle = "Alya Sometimes Hides Her Feelings in Russian",
            ogAuthor = "Sansan Sun, Tenamachi Saho",
            ogGenre = listOf("Shounen", "Romance", "Comedy"),
        )
        assertEquals(
            listOf("Shounen", "Romance", "Sansan Sun", "Tenamachi Saho"),
            MangaScreenModel.buildSameSourceFallbackQueries(multiAuthor),
        )
        assertEquals("Shounen", MangaScreenModel.buildSameSourceFallbackQuery(multiAuthor))

        val withGenericFirst = Manga.create().copy(
            ogTitle = "Series B",
            ogAuthor = " ",
            ogGenre = listOf("Manga", "Manhwa", "Action", "Adventure"),
        )
        assertEquals(
            listOf("Action", "Adventure"),
            MangaScreenModel.buildSameSourceFallbackQueries(withGenericFirst),
        )

        val onlyGeneric = Manga.create().copy(
            ogTitle = "Series C",
            ogAuthor = null,
            ogGenre = listOf("Webtoon"),
        )
        assertEquals(listOf("Webtoon"), MangaScreenModel.buildSameSourceFallbackQueries(onlyGeneric))

        val empty = Manga.create().copy(
            ogTitle = "Series D",
            ogAuthor = null,
            ogGenre = emptyList(),
        )
        assertTrue(MangaScreenModel.buildSameSourceFallbackQueries(empty).isEmpty())
        assertNull(MangaScreenModel.buildSameSourceFallbackQuery(empty))
    }

    @Test
    fun `deduplicateInlineSuggestions excludes current title and duplicates`() {
        val candidates = listOf(
            Manga.create().copy(id = 1L, ogTitle = "Isekai Yakkyoku"),
            Manga.create().copy(id = 2L, ogTitle = "  isekai yakkyoku "),
            Manga.create().copy(id = 3L, ogTitle = "Parallel World Pharmacy"),
            Manga.create().copy(id = 4L, ogTitle = "parallel world pharmacy"),
            Manga.create().copy(id = 5L, ogTitle = "Ascendance of a Bookworm"),
        )
        val result = MangaScreenModel.deduplicateInlineSuggestions("Isekai Yakkyoku", candidates)
        assertEquals(listOf("Parallel World Pharmacy", "Ascendance of a Bookworm"), result.map { it.ogTitle })
    }
}
