package com.shinku.reader.domain.ai

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class AiKeyPoolSelectorTest {

    @Test
    fun `selectNextKey picks lowest priority number among active enabled keys`() {
        val keys = listOf(
            AiKeyMetadata(id = "k2", provider = "gemini", alias = "Secondary", maskedHint = "AIza...2222", priority = 2),
            AiKeyMetadata(id = "k1", provider = "gemini", alias = "Primary", maskedHint = "AIza...1111", priority = 1),
            AiKeyMetadata(id = "k0", provider = "openrouter", alias = "OR", maskedHint = "sk-o...0000", priority = 0),
        )
        val picked = AiKeyPoolSelector.selectNextKey(keys, "gemini", nowMs = 1_000L)
        assertEquals("k1", picked?.id)
    }

    @Test
    fun `markQuotaExhausted rotates to next key until cooldown expires`() {
        val keys = listOf(
            AiKeyMetadata(id = "k1", provider = "gemini", alias = "Primary", maskedHint = "AIza...1111", priority = 1),
            AiKeyMetadata(id = "k2", provider = "gemini", alias = "Backup", maskedHint = "AIza...2222", priority = 2),
        )
        val after429 = AiKeyPoolSelector.markQuotaExhausted(keys, "k1", nowMs = 10_000L, cooldownMs = 60_000L)

        // During cooldown, k2 is selected
        assertEquals("k2", AiKeyPoolSelector.selectNextKey(after429, "gemini", nowMs = 20_000L)?.id)

        // After cooldown expires, k1 becomes eligible again
        assertEquals("k1", AiKeyPoolSelector.selectNextKey(after429, "gemini", nowMs = 75_000L)?.id)
    }

    @Test
    fun `markInvalid excludes key until manually reset`() {
        val keys = listOf(
            AiKeyMetadata(id = "k1", provider = "gemini", alias = "Primary", maskedHint = "AIza...1111", priority = 1),
        )
        val after401 = AiKeyPoolSelector.markInvalid(keys, "k1")
        assertNull(AiKeyPoolSelector.selectNextKey(after401, "gemini", nowMs = 999_999L))
    }

    @Test
    fun `maskApiKey hides secret middle characters`() {
        assertEquals("AIza...WXYZ", AiKeyPoolSelector.maskApiKey("AIzaSyDummySecretKeyWXYZ"))
        assertEquals("****", AiKeyPoolSelector.maskApiKey("short"))
    }
}
