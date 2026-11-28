package com.shinku.reader.ui.browse.feed

import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.domain.track.model.Track
import com.shinku.reader.ui.library.seriesIdentities
import org.junit.jupiter.api.Assertions.assertEquals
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

    private fun manga(id: Long, title: String, author: String?, tags: List<String>, source: Long) =
        Manga.create().copy(id = id, ogTitle = title, ogAuthor = author, ogGenre = tags, source = source)
}
