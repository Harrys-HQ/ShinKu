package com.shinku.reader.ui.browse.feed

import com.shinku.reader.domain.manga.model.Manga
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class FeedContentFilterTest {

    private val base = Manga.create()

    @Test
    fun `safeMode presets handle adult, suggestive, and no-data titles honestly`() {
        val clean = base.copy(id = 1L, ogGenre = listOf("Action", "Fantasy", "Manga"))
        val suggestive = base.copy(id = 2L, ogGenre = listOf("Romance", "Ecchi", "Manga"))
        val adult = base.copy(id = 3L, ogGenre = listOf("Adult", "Hentai"))
        val noData = base.copy(id = 4L, ogGenre = null)

        val mixedInclude = ContentFilterConfig(safeMode = SafeModePreset.MIXED, includeNoData = true)
        assertTrue(FeedContentFilter.matches(clean, mixedInclude))
        assertTrue(FeedContentFilter.matches(suggestive, mixedInclude))
        assertFalse(FeedContentFilter.matches(adult, mixedInclude))
        assertTrue(FeedContentFilter.matches(noData, mixedInclude))

        val safeExcludeNoData = ContentFilterConfig(safeMode = SafeModePreset.SAFE, includeNoData = false)
        assertTrue(FeedContentFilter.matches(clean, safeExcludeNoData))
        assertFalse(FeedContentFilter.matches(suggestive, safeExcludeNoData))
        assertFalse(FeedContentFilter.matches(adult, safeExcludeNoData))
        assertFalse(FeedContentFilter.matches(noData, safeExcludeNoData))

        val adultOnly = ContentFilterConfig(safeMode = SafeModePreset.ADULT_ONLY, includeNoData = false)
        assertFalse(FeedContentFilter.matches(clean, adultOnly))
        assertTrue(FeedContentFilter.matches(adult, adultOnly))
    }

    @Test
    fun `mediaType filter classifies declared tags and no-data titles`() {
        val manhwa = base.copy(id = 1L, ogGenre = listOf("Action", "Manhwa"))
        val manhua = base.copy(id = 2L, ogGenre = listOf("Fantasy", "Manhua"))
        val manga = base.copy(id = 3L, ogGenre = listOf("Comedy", "Manga"))
        val noData = base.copy(id = 4L, ogGenre = listOf("Action", "Adventure"))

        assertEquals(MediaTypeFilter.MANHWA, FeedContentFilter.classifyMediaType(manhwa.genre))
        assertEquals(MediaTypeFilter.MANHUA, FeedContentFilter.classifyMediaType(manhua.genre))
        assertEquals(MediaTypeFilter.MANGA, FeedContentFilter.classifyMediaType(manga.genre))
        assertEquals(MediaTypeFilter.NO_DATA, FeedContentFilter.classifyMediaType(noData.genre))

        val manhwaStrict = ContentFilterConfig(mediaType = MediaTypeFilter.MANHWA, includeNoData = false)
        assertTrue(FeedContentFilter.matches(manhwa, manhwaStrict))
        assertFalse(FeedContentFilter.matches(manga, manhwaStrict))
        assertFalse(FeedContentFilter.matches(noData, manhwaStrict))

        val noDataOnly = ContentFilterConfig(mediaType = MediaTypeFilter.NO_DATA)
        assertTrue(FeedContentFilter.matches(noData, noDataOnly))
        assertFalse(FeedContentFilter.matches(manhwa, noDataOnly))
    }

    @Test
    fun `hideAiDeclared filters only explicitly tagged AI titles`() {
        val aiTagged = base.copy(id = 1L, ogGenre = listOf("Fantasy", "AI-generated"))
        val untagged = base.copy(id = 2L, ogGenre = listOf("Fantasy"))
        val config = ContentFilterConfig(hideAiDeclared = true)

        assertFalse(FeedContentFilter.matches(aiTagged, config))
        assertTrue(FeedContentFilter.matches(untagged, config))
    }

    @Test
    fun `preview counts unique loaded titles and metadata coverage accurately`() {
        val items = listOf(
            base.copy(id = 1L, ogGenre = listOf("Action", "Manga")),
            base.copy(id = 1L, ogGenre = listOf("Action", "Manga")), // duplicate ID
            base.copy(id = 2L, ogGenre = listOf("Adult", "Hentai")),
            base.copy(id = 3L, ogGenre = null),
        )
        val config = ContentFilterConfig(safeMode = SafeModePreset.MIXED, includeNoData = true)
        val stats = FeedContentFilter.preview(items, config)

        assertEquals(3, stats.totalLoaded)
        assertEquals(2, stats.matchingCount)
        assertEquals(2, stats.withMetadataCount)
        assertEquals(1, stats.noDataCount)
    }
}
