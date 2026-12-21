package com.shinku.reader.domain.ai

import com.shinku.reader.core.common.preference.InMemoryPreferenceStore
import com.shinku.reader.exh.source.ShinKuPreferences
import eu.kanade.tachiyomi.network.NetworkHelper
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OpenAiCompatibleEngineTest {

    private val networkHelper: NetworkHelper = mockk(relaxed = true)

    @Test
    fun `custom provider with blank baseUrl reports unavailable`() {
        val store = InMemoryPreferenceStore(
            sequenceOf(
                InMemoryPreferenceStore.InMemoryPreference("pref_ai_engine_provider", "custom", "auto"),
                InMemoryPreferenceStore.InMemoryPreference("pref_openai_base_url", "   ", "https://api.openai.com/v1"),
            ),
        )
        val prefs = ShinKuPreferences(store)

        val config = OpenAiCompatibleEngine(networkHelper, prefs).resolveConfig()
        assertEquals("custom", config.provider)
        assertEquals("", config.baseUrl)
        assertFalse(config.isAvailable)
    }

    @Test
    fun `auto provider falls back to OpenAI key when OpenRouter key is blank and prefers OpenRouter when set`() {
        val openAiOnlyStore = InMemoryPreferenceStore(
            sequenceOf(
                InMemoryPreferenceStore.InMemoryPreference("pref_ai_engine_provider", "auto", "auto"),
                InMemoryPreferenceStore.InMemoryPreference("pref_openrouter_api_key", "", ""),
                InMemoryPreferenceStore.InMemoryPreference("pref_openai_api_key", "sk-openai-1234", ""),
            ),
        )
        val openAiFallback = OpenAiCompatibleEngine(networkHelper, ShinKuPreferences(openAiOnlyStore)).resolveConfig()
        assertEquals("openai", openAiFallback.provider)
        assertEquals("sk-openai-1234", openAiFallback.apiKey)
        assertTrue(openAiFallback.isAvailable)
        assertFalse(openAiFallback.isOpenRouter)

        val openRouterStore = InMemoryPreferenceStore(
            sequenceOf(
                InMemoryPreferenceStore.InMemoryPreference("pref_ai_engine_provider", "auto", "auto"),
                InMemoryPreferenceStore.InMemoryPreference("pref_openrouter_api_key", "sk-or-5678", ""),
                InMemoryPreferenceStore.InMemoryPreference("pref_openai_api_key", "sk-openai-1234", ""),
            ),
        )
        val openRouterPreferred = OpenAiCompatibleEngine(networkHelper, ShinKuPreferences(openRouterStore)).resolveConfig()
        assertEquals("openrouter", openRouterPreferred.provider)
        assertEquals("sk-or-5678", openRouterPreferred.apiKey)
        assertTrue(openRouterPreferred.isOpenRouter)
    }
}
