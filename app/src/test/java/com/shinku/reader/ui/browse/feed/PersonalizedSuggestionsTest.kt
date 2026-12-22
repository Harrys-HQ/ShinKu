package com.shinku.reader.ui.browse.feed

import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.track.model.Track
import com.shinku.reader.ui.library.seriesIdentities
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PersonalizedSuggestionsTest {
    @Test
    fun `shows typed results and filters existing library identities`() {
        val anchor = manga(1, "Voyage", "Writer", listOf("Space", "Adventure"), 7)
        val sequel = manga(2, "Voyage: Beyond", "Writer", emptyList(), 8)
        val similar = manga(3, "Starships", null, listOf("Space", "Adventure"), 8)
        val source = manga(4, "Cookbook", null, emptyList(), 7)
        val tag = manga(5, "Time machine", null, listOf("Space"), 8)
        val alternate = manga(6, "Unrelated display title", null, listOf("Space"), 8)
        val sections = personalizedSections(
            candidates = listOf(sequel, similar, source, tag, alternate, anchor),
            library = listOf(anchor),
            readingHistory = listOf(anchor),
            preferredTags = listOf("SPACE"),
            identities = mapOf(6L to 1L),
        )
        assertEquals(
            mapOf(SuggestionType.FRANCHISE to 2L, SuggestionType.SIMILARITY to 3L, SuggestionType.SOURCE to 4L, SuggestionType.TAG to 5L),
            sections.associate { it.type to it.titles.single().id },
        )
    }

    @Test
    fun `matching names alone do not hide unrelated series`() {
        fun track(id: Long) = Track(id, id, 9, 42, null, "Voyage", 0.0, 0, 0, 0.0, "", 0, 0, false)
        val series = seriesIdentities(
            titles = mapOf(1L to "Voyage", 2L to " voyage ", 3L to "Voyage", 4L to "Alternate name", 5L to "Different work"),
            mergeMembership = mapOf(2L to 31L, 4L to 31L),
            tracks = mapOf(1L to listOf(track(1)), 2L to listOf(track(2)), 5L to listOf(track(5))),
        )
        assertEquals(mapOf(1L to 1L, 2L to 1L, 3L to 3L, 4L to 1L, 5L to 5L), series)
    }

    @Test
    fun `recencyDecay halves score at halfLifeDays and returns 1 for non-positive days`() {
        assertEquals(1.0, recencyDecay(0.0, 30.0), 1e-6)
        assertEquals(1.0, recencyDecay(-5.0, 30.0), 1e-6)
        assertEquals(0.5, recencyDecay(30.0, 30.0), 1e-6)
        assertEquals(0.25, recencyDecay(60.0, 30.0), 1e-6)
    }

    @Test
    fun `personalizedSections produces explainable reasons and ranks by recency-weighted score`() {
        val now = 100L * 86_400_000L
        val oldAnchor = manga(1, "Old Anchor", "Author A", listOf("Fantasy", "Magic"), 7)
            .copy(lastModifiedAt = now - 60L * 86_400_000L)
        val recentAnchor = manga(2, "Recent Anchor", "Author B", listOf("Action", "Sci-Fi"), 8)
            .copy(lastModifiedAt = now - 1L * 86_400_000L)

        val oldSim = manga(3, "Older Pick", null, listOf("Fantasy", "Magic"), 9)
        val recentSim = manga(4, "Newer Pick", null, listOf("Action", "Sci-Fi"), 9)

        val sections = personalizedSections(
            candidates = listOf(oldSim, recentSim),
            library = listOf(oldAnchor, recentAnchor),
            readingHistory = listOf(oldAnchor, recentAnchor),
            preferredTags = emptyList(),
            identities = emptyMap(),
            nowMs = now,
        )

        val similarity = sections.single { it.type == SuggestionType.SIMILARITY }
        assertEquals(listOf(4L, 3L), similarity.titles.map { it.id })
        assertTrue(similarity.reasons[4L].orEmpty().contains("Recent Anchor"))
        assertTrue(similarity.summaryReason.orEmpty().contains("Recent Anchor"))
    }

    @Test
    fun `sortFeedTitles supports title ascending and reproducible seeded shuffle`() {
        val titles = listOf(
            manga(1, "Zebra", null, emptyList(), 1),
            manga(2, "Alpha", null, emptyList(), 1),
            manga(3, "Middle", null, emptyList(), 1),
        )

        assertEquals(
            listOf("Alpha", "Middle", "Zebra"),
            sortFeedTitles(titles, FeedSortOrder.TITLE_ASC).map { it.title },
        )

        val shuffle1 = sortFeedTitles(titles, FeedSortOrder.SEEDED_RANDOM, seed = 42L).map { it.id }
        val shuffle2 = sortFeedTitles(titles, FeedSortOrder.SEEDED_RANDOM, seed = 42L).map { it.id }
        assertEquals(shuffle1, shuffle2)
    }

    private fun manga(id: Long, title: String, author: String?, tags: List<String>, source: Long) =
        Manga.create().copy(id = id, ogTitle = title, ogAuthor = author, ogGenre = tags, source = source)
}
