package com.shinku.reader.presentation.more.settings.widget

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AiSetupStatusTest {

    @Test
    fun `maskApiKey hides secret prefix and handles blank or short keys`() {
        assertEquals("", AiSetupHelper.maskApiKey("   "))
        assertEquals("••••", AiSetupHelper.maskApiKey("abc"))
        assertEquals("••••6789", AiSetupHelper.maskApiKey("  sk-or-v1-123456789  "))
    }

    @Test
    fun `buildSnapshot reflects configured, missing, and local custom states`() {
        val configured = AiSetupHelper.buildSnapshot(
            provider = "cloud",
            apiKey = "AIzaSySecretKey1234",
            model = "gemini-2.5-flash",
            baseUrl = "",
            translationEngine = "gemini_cloud",
        )
        assertEquals("Google Gemini", configured.providerLabel)
        assertEquals(AiCredentialState.CONFIGURED, configured.credentialState)
        assertEquals("Key saved (••••1234)", configured.credentialSummary)
        assertEquals("gemini-2.5-flash", configured.modelSummary)
        assertEquals("Cloud ready (asks before sending)", configured.discoverySummary)
        assertEquals("Cloud AI (asks before sending)", configured.translationSummary)

        val missingKeyFallback = AiSetupHelper.buildSnapshot(
            provider = "openrouter",
            apiKey = "",
            model = "auto",
            baseUrl = "",
            translationEngine = "gemini_cloud",
        )
        assertEquals("OpenRouter", missingKeyFallback.providerLabel)
        assertEquals(AiCredentialState.MISSING_KEY, missingKeyFallback.credentialState)
        assertTrue(missingKeyFallback.discoverySummary.contains("plain reading still works"))
        assertTrue(missingKeyFallback.translationSummary.contains("falls back to on-device"))

        val localCustom = AiSetupHelper.buildSnapshot(
            provider = "custom",
            apiKey = "",
            model = "llama3",
            baseUrl = "http://10.0.2.2:11434/v1",
            translationEngine = "mlkit",
        )
        assertEquals(AiCredentialState.OPTIONAL_LOCAL, localCustom.credentialState)
        assertEquals("On-device ML Kit (offline)", localCustom.translationSummary)

        val missingBaseUrl = AiSetupHelper.buildSnapshot(
            provider = "custom",
            apiKey = "",
            model = "",
            baseUrl = "   ",
            translationEngine = "auto",
        )
        assertEquals(AiCredentialState.MISSING_BASE_URL, missingBaseUrl.credentialState)
        assertEquals("Auto", missingBaseUrl.modelSummary)
    }

    @Test
    fun `formatActionableError classifies common failures and redacts secrets`() {
        val secret = "sk-secret-key-9999"

        val authErr = AiSetupHelper.formatActionableError("HTTP 401 Unauthorized for $secret", secret, "openai")
        assertTrue(authErr.contains("Authentication failed"))
        assertFalse(authErr.contains(secret))

        val quotaErr = AiSetupHelper.formatActionableError("429 RESOURCE_EXHAUSTED quota exceeded", secret, "cloud")
        assertTrue(quotaErr.contains("Rate limit or quota reached"))

        val notFoundErr = AiSetupHelper.formatActionableError("404 model not found", secret, "custom")
        assertTrue(notFoundErr.contains("base URL"))

        val networkErr = AiSetupHelper.formatActionableError("UnknownHostException: api.groq.com", secret, "groq")
        assertTrue(networkErr.contains("internet connection"))

        val genericErr = AiSetupHelper.formatActionableError("Unexpected error with $secret", secret, "deepseek")
        assertTrue(genericErr.contains("[redacted]"))
        assertFalse(genericErr.contains(secret))
    }
}
