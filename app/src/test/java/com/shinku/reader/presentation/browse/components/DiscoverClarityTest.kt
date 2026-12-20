package com.shinku.reader.presentation.browse.components

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DiscoverClarityTest {

    @Test
    fun `fallbackBannerMessage distinguishes missing sources, failures, and offline fallback`() {
        val noSources = DiscoverClarityHelper.fallbackBannerMessage(activeSourceCount = 0, failedSourceCount = 0)
        assertTrue(noSources.contains("no active sources"))

        val singleFailure = DiscoverClarityHelper.fallbackBannerMessage(activeSourceCount = 3, failedSourceCount = 1)
        assertTrue(singleFailure.contains("1 active source could not be reached"))

        val multiFailure = DiscoverClarityHelper.fallbackBannerMessage(activeSourceCount = 3, failedSourceCount = 2)
        assertTrue(multiFailure.contains("2 active sources could not be reached"))

        val genericFallback = DiscoverClarityHelper.fallbackBannerMessage(activeSourceCount = 3, failedSourceCount = 0)
        assertTrue(genericFallback.contains("live sources load or are unavailable"))
    }

    @Test
    fun `forYouSubtitle reflects library fallback and top user genres`() {
        assertEquals(
            "From your library while live sources are unavailable",
            DiscoverClarityHelper.forYouSubtitle(isLibraryFallback = true, topUserGenres = listOf("Action", "Fantasy")),
        )
        assertEquals(
            "Because you read Action & Fantasy",
            DiscoverClarityHelper.forYouSubtitle(isLibraryFallback = false, topUserGenres = listOf("Action", "Fantasy", "Comedy")),
        )
        assertEquals(
            "Based on your reading genres",
            DiscoverClarityHelper.forYouSubtitle(isLibraryFallback = false, topUserGenres = emptyList()),
        )
    }

    @Test
    fun `genreHighlightSubtitle distinguishes live and library fallback`() {
        assertEquals(
            "From your library in Action",
            DiscoverClarityHelper.genreHighlightSubtitle("Action", isLibraryFallback = true),
        )
        assertEquals(
            "New chapters and popular picks in Action",
            DiscoverClarityHelper.genreHighlightSubtitle("Action", isLibraryFallback = false),
        )
    }
}
