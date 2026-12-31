package com.shinku.reader.domain.content

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class UserContentProfileTest {

    @Test
    fun `empty profile matches everything neutrally`() {
        val profile = UserContentProfile()
        assertEquals(ProfileMatchResult.NEUTRAL, UserContentProfileEvaluator.evaluate(profile, listOf("Action", "Gore")))
        assertTrue(UserContentProfileEvaluator.matches(profile, listOf("Action", "Gore")))
    }

    @Test
    fun `blocked tag rejects matching item case-insensitively`() {
        val profile = UserContentProfile(blockedTags = setOf("  NTR ", "Gore"))
        assertEquals(
            ProfileMatchResult.BLOCKED_BY_TAG,
            UserContentProfileEvaluator.evaluate(profile, listOf("Drama", "gore")),
        )
        assertFalse(UserContentProfileEvaluator.matches(profile, listOf("Drama", "gore")))
    }

    @Test
    fun `allowed tag overrides blocked tag`() {
        val profile = UserContentProfile(
            blockedTags = setOf("gore"),
            allowedTags = setOf("seinen"),
        )
        assertEquals(
            ProfileMatchResult.ALLOWED,
            UserContentProfileEvaluator.evaluate(profile, listOf("Seinen", "Gore")),
        )
        assertTrue(UserContentProfileEvaluator.matches(profile, listOf("Seinen", "Gore")))
    }

    @Test
    fun `custom keyword blocks matching searchable text`() {
        val profile = UserContentProfile(customKeywords = setOf("harem"))
        assertEquals(
            ProfileMatchResult.BLOCKED_BY_KEYWORD,
            UserContentProfileEvaluator.evaluate(
                profile = profile,
                tags = listOf("Fantasy"),
                searchableText = "Another Isekai Harem Adventure",
            ),
        )
    }

    @Test
    fun `export and import round trip preserves normalized profile`() {
        val original = UserContentProfile(
            blockedTags = setOf(" Gore ", "Ecchi"),
            allowedTags = setOf("Slice of Life"),
            customKeywords = setOf("Reincarnated"),
            blockAiDeclared = true,
        )
        val encoded = UserContentProfileEvaluator.exportJson(original)
        val decoded = UserContentProfileEvaluator.importJson(encoded).getOrThrow()
        assertEquals(original.normalized(), decoded)
    }

    @Test
    fun `import invalid json returns failure`() {
        val result = UserContentProfileEvaluator.importJson("{not valid json")
        assertTrue(result.isFailure)
    }
}
