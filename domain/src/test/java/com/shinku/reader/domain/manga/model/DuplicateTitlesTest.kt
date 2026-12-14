package com.shinku.reader.domain.manga.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DuplicateTitlesTest {

    @Test
    fun `issue 74 benchmark pairs match expected duplicate classification`() {
        assertFalse(DuplicateTitles.areDuplicates(titleA = "Naruto", titleB = "Naruto: Boruto"))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "One Piece", titleB = "One Piece Party"))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "Tokyo Ghoul", titleB = "Tokyo Ghoul:re"))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "Berserk", titleB = "Berserk of Gluttony"))

        assertTrue(DuplicateTitles.areDuplicates(titleA = "Solo Leveling", titleB = "Solo Leveling"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "Berserk", titleB = "Berserk [Oficial] (Español)"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "Berserk [Oficial] (Español)", titleB = "Berserk"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "Gantz 1", titleB = "Gantz 2"))
        assertFalse(
            DuplicateTitles.areDuplicates(
                titleA = "Berserk",
                authorA = "Kentaro Miura",
                titleB = "Berserk",
                authorB = "Other Author",
            ),
        )
    }

    @Test
    fun `folds accents and strips volume or edition markers`() {
        assertTrue(DuplicateTitles.areDuplicates(titleA = "Pokémon", titleB = "Pokemon"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "Café", titleB = "Cafe"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "Berserk Tomo 3", titleB = "Berserk"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "Gantz Vol. 2", titleB = "Gantz v1"))
    }

    @Test
    fun `preserves numeric-only titles and fully bracketed titles`() {
        assertTrue(DuplicateTitles.areDuplicates(titleA = "86", titleB = "86"))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "86", titleB = "87"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "[Oshi no Ko]", titleB = "Oshi no Ko"))
    }

    @Test
    fun `rejects blank and punctuation-only titles`() {
        assertFalse(DuplicateTitles.areDuplicates(titleA = "", titleB = ""))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "   ", titleB = "   "))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "---", titleB = "---"))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "---", titleB = "Berserk"))
    }

    @Test
    fun `author tie-breaking handles missing, reordered, shared surname, initials, and CJK`() {
        assertTrue(
            DuplicateTitles.areDuplicates(
                titleA = "Berserk",
                authorA = null,
                titleB = "Berserk",
                authorB = "Kentaro Miura",
            ),
        )
        assertTrue(
            DuplicateTitles.areDuplicates(
                titleA = "Berserk",
                authorA = "   ",
                titleB = "Berserk",
                authorB = "Kentaro Miura",
            ),
        )
        assertTrue(
            DuplicateTitles.areDuplicates(
                titleA = "Berserk",
                authorA = "Kentaro Miura",
                titleB = "Berserk",
                authorB = "Miura, Kentaro",
            ),
        )
        assertTrue(
            DuplicateTitles.areDuplicates(
                titleA = "Berserk",
                authorA = "Kentaro Miura",
                titleB = "Berserk",
                authorB = "Miura",
            ),
        )
        assertFalse(
            DuplicateTitles.areDuplicates(
                titleA = "Berserk",
                authorA = "A. Miura",
                titleB = "Berserk",
                authorB = "A. Smith",
            ),
        )
        assertTrue(DuplicateTitles.areDuplicates(titleA = "ベルセルク", titleB = "ベルセルク"))
        assertTrue(DuplicateTitles.areDuplicates(titleA = "ベルセルク", titleB = "ベルセルク 2"))
        assertFalse(DuplicateTitles.areDuplicates(titleA = "ベルセルク", titleB = "ベルセルク 外伝"))
    }

    @Test
    fun `matches fast path agrees with areDuplicates across cases`() {
        val pairs = listOf(
            Triple("Naruto", null, "Naruto: Boruto" to null),
            Triple("Berserk", "Kentaro Miura", "Berserk [Oficial] (Español)" to "Miura, Kentaro"),
            Triple("Berserk", "Kentaro Miura", "Berserk" to "Other Author"),
            Triple("Gantz 1", null, "Gantz 2" to null),
            Triple("86", null, "87" to null),
            Triple("", null, "Berserk" to null),
        )
        for ((titleA, authorA, candidate) in pairs) {
            val (titleB, authorB) = candidate
            val key = DuplicateTitles.keyOf(titleA, authorA)
            assertEquals(
                DuplicateTitles.areDuplicates(titleA, authorA, titleB, authorB),
                DuplicateTitles.matches(key, titleB, authorB),
            )
        }
    }
}
