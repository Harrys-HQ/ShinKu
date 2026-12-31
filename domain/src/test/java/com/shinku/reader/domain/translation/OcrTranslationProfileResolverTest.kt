package com.shinku.reader.domain.translation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class OcrTranslationProfileResolverTest {

    @Test
    fun `manga rule takes precedence over language pair and global defaults`() {
        val pairKey = OcrTranslationProfileResolver.pairKey("Japanese", "English")
        val set = OcrTranslationProfileSet(
            mangaRules = mapOf(
                42L to OcrTranslationRule(
                    engine = "mlkit",
                    sourceLanguage = "Japanese",
                    targetLanguage = "Spanish",
                    autoTranslate = true,
                    skipConfirmation = true,
                ),
            ),
            languagePairRules = mapOf(
                pairKey to OcrTranslationRule(
                    engine = "cloud",
                    autoTranslate = false,
                    skipConfirmation = false,
                ),
            ),
        )

        val resolved = OcrTranslationProfileResolver.resolve(
            profileSet = set,
            mangaId = 42L,
            globalEngine = "cloud",
            globalSourceLang = "Japanese",
            globalTargetLang = "English",
        )

        assertEquals("mlkit", resolved.engine)
        assertEquals("Spanish", resolved.targetLanguage)
        assertTrue(resolved.autoTranslate)
        assertTrue(resolved.skipConfirmation)
        assertEquals("manga:42", resolved.matchedScope)
    }

    @Test
    fun `language pair rule applies when manga has no specific override`() {
        val pairKey = OcrTranslationProfileResolver.pairKey("Korean", "English")
        val set = OcrTranslationProfileSet(
            languagePairRules = mapOf(
                pairKey to OcrTranslationRule(
                    engine = "cloud",
                    autoTranslate = true,
                    skipConfirmation = true,
                ),
            ),
        )

        val resolved = OcrTranslationProfileResolver.resolve(
            profileSet = set,
            mangaId = 99L,
            globalEngine = "mlkit",
            globalSourceLang = "Korean",
            globalTargetLang = "English",
        )

        assertEquals("cloud", resolved.engine)
        assertEquals("Korean", resolved.sourceLanguage)
        assertEquals("English", resolved.targetLanguage)
        assertTrue(resolved.autoTranslate)
        assertEquals("pair:$pairKey", resolved.matchedScope)
    }

    @Test
    fun `falls back to global defaults when no rules match`() {
        val resolved = OcrTranslationProfileResolver.resolve(
            profileSet = OcrTranslationProfileSet(),
            mangaId = 10L,
            globalEngine = "mlkit",
            globalSourceLang = "Auto-Detect",
            globalTargetLang = "English",
        )

        assertEquals("mlkit", resolved.engine)
        assertFalse(resolved.autoTranslate)
        assertFalse(resolved.skipConfirmation)
        assertEquals("global", resolved.matchedScope)
    }

    @Test
    fun `json export and import round-trip preserves rules`() {
        val original = OcrTranslationProfileSet(
            mangaRules = mapOf(7L to OcrTranslationRule(engine = "cloud", targetLanguage = "French", skipConfirmation = true)),
            languagePairRules = mapOf("japanese->english" to OcrTranslationRule(autoTranslate = true)),
        )
        val encoded = OcrTranslationProfileResolver.exportJson(original)
        val decoded = OcrTranslationProfileResolver.importJson(encoded).getOrThrow()
        assertEquals(original, decoded)
    }
}
