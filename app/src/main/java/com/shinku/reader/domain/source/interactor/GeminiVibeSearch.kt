package com.shinku.reader.domain.source.interactor

import com.shinku.reader.core.common.util.lang.withIOContext
import com.shinku.reader.domain.ai.GeminiApi
import com.shinku.reader.domain.ai.OpenAiCompatibleEngine
import com.shinku.reader.domain.ai.forReaderContext
import com.shinku.reader.exh.source.ShinKuPreferences
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class GeminiVibeSearch(
    private val networkHelper: NetworkHelper,
    private val shinkuPreferences: ShinKuPreferences = Injekt.get(),
    private val aiEngineRegistry: com.shinku.reader.domain.ai.AiEngineRegistry = Injekt.get(),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val vibeCache = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, List<String>>(50, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > 50
    })

    private val similarCache = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, List<String>>(50, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<String>>?): Boolean = size > 50
    })

    private val recapCache = java.util.Collections.synchronizedMap(object : LinkedHashMap<String, String>(30, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > 30
    })

    private val readerContextClient by lazy { networkHelper.client.forReaderContext() }

    suspend fun getMangaTitles(query: String, apiKey: String, model: String): List<String> {
        val cacheKey = query.trim().lowercase()
        vibeCache[cacheKey]?.let { return it }

        return withIOContext {
            try {
                val activeEngine = aiEngineRegistry.getActiveEngine()
                val prompt = """
                    You are a manga discovery expert. Based on the following user description, provide a list of up to 10 real manga titles that match the "vibe".
                    User Description: "$query"
                    Return ONLY a JSON array of strings containing the titles. No extra text.
                    Example: ["Title 1", "Title 2"]
                """.trimIndent()
                val result = activeEngine.generateTitles(prompt)
                val titles = result.getOrElse { callGemini(query, apiKey, model) }
                if (titles.isNotEmpty()) {
                    vibeCache[cacheKey] = titles
                }
                titles
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    suspend fun getLatestUserAgent(apiKey: String, model: String, currentUa: String): String {
        return withIOContext {
            if (!shinkuPreferences.isAiConfigured() && apiKey.isBlank()) return@withIOContext ""
            try {
                val prompt = "Based on this User-Agent string: '$currentUa', provide the latest stable version of it for the same browser and platform. Return ONLY the updated User-Agent string, no extra text."
                val text = callGeminiForText(prompt, apiKey, model)
                if (text.startsWith("Error:")) "" else text.trim().removeSurrounding("\"")
            } catch (e: Exception) {
                ""
            }
        }
    }

    internal suspend fun getSimilarManga(
        title: String,
        description: String,
        apiKey: String,
        model: String,
        authorize: AuthorizeAiContext,
    ): List<String> {
        val cacheKey = "$title::$description".lowercase()
        similarCache[cacheKey]?.let { return it }

        return withIOContext {
            if (!shinkuPreferences.isAiConfigured() && apiKey.isBlank()) return@withIOContext emptyList()
            try {
                val prompt = """
                    Based on the supplied manga details, suggest 5-10 other real manga titles with a similar tone or themes.
                    Return ONLY a JSON array of strings.
                """.trimIndent()
                val text = sendContext(
                    RemoteAiPrompt(prompt, mapOf(RemoteAiContext.SERIES_DETAILS to "Series: $title\nDescription: $description")),
                    apiKey, model, authorize,
                )
                val start = text.indexOf("[")
                val end = text.lastIndexOf("]") + 1
                if (start != -1 && end > start) {
                    val jsonArray = text.substring(start, end)
                    val titles = json.decodeFromString<List<String>>(jsonArray)
                    if (titles.isNotEmpty()) {
                        similarCache[cacheKey] = titles
                    }
                    titles
                } else {
                    emptyList()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    internal suspend fun explainFootnotes(
        text: String,
        apiKey: String,
        model: String,
        authorize: AuthorizeAiContext,
    ): String {
        return sendContext(
            RemoteAiPrompt(
                "Explain any cultural references, puns, or nuances in the supplied manga page text. Be concise.",
                mapOf(RemoteAiContext.PAGE_TEXT to text),
            ),
            apiKey,
            model,
            authorize,
        )
    }

    fun cleanMangaTitle(title: String): String {
        return title
            .replace("\\[.*?]".toRegex(), "")
            .replace("\\(.*?\\)".toRegex(), "")
            .replace("\\{.*?\\}".toRegex(), "")
            .replace("(?i)^(\\s*ch\\.?\\s*\\d+.*?-|chapter\\s*\\d+.*?-)", "")
            .trim()
            .ifBlank { title }
    }

    internal suspend fun explainCharacterAndLoreCodex(
        text: String,
        mangaTitle: String,
        chapterName: String,
        apiKey: String,
        model: String,
        synopsis: String? = null,
        authorize: AuthorizeAiContext,
    ): String {
        val cleanTitle = cleanMangaTitle(mangaTitle)
        val seriesDetails = buildString {
            appendLine("Series: $cleanTitle")
            if (!synopsis.isNullOrBlank()) {
                appendLine("Series Premise / Synopsis: ${synopsis.trim().take(600)}")
            }
        }
        val prompt = RemoteAiPrompt(
            "Explain the characters, factions, and terminology referenced in the supplied page. " +
                "Use only the supplied context. Do not reveal events beyond the page or the specified chapter.",
            mapOf(
                RemoteAiContext.PAGE_TEXT to text,
                RemoteAiContext.SERIES_DETAILS to seriesDetails,
                RemoteAiContext.READING_HISTORY to chapterName.takeIf(String::isNotBlank)?.let { "Current chapter: $it" }.orEmpty(),
            ),
            required = setOf(RemoteAiContext.PAGE_TEXT),
        )
        return sendContext(prompt, apiKey, model, authorize)
    }

    suspend fun translateText(text: String, apiKey: String, model: String, targetLanguage: String = "English"): String {
        return callGeminiForText(
            "Translate this manga text to $targetLanguage, preserving the tone and style: \"$text\". Return ONLY the translation.",
            apiKey,
            model,
        )
    }

    @kotlinx.serialization.Serializable
    data class TranslationBlockInput(
        val id: Int,
        val text: String,
    )

    @kotlinx.serialization.Serializable
    data class TranslationBlockOutput(
        val id: Int,
        val text: String,
    )

    internal class ReaderTranslationProvider(
        val cacheIdentity: String,
        val destination: String,
        val send: suspend (String) -> String,
    )

    internal fun readerTranslationProvider(apiKey: String, model: String): ReaderTranslationProvider? {
        val compatibleEngine = aiEngineRegistry.getActiveEngine() as? OpenAiCompatibleEngine
        val compatibleConfig = compatibleEngine?.resolveConfig()?.takeIf { it.isAvailable }
        if (compatibleEngine != null && compatibleConfig != null) {
            val destination = compatibleConfig.readerDestination ?: return null
            return ReaderTranslationProvider(
                cacheIdentity = "${compatibleConfig.provider}|${compatibleConfig.baseUrl}|${compatibleConfig.model}",
                destination = destination,
            ) { prompt ->
                compatibleEngine.generateApprovedReaderText(prompt, compatibleConfig)
                    .getOrElse { error("Cloud AI request failed") }
            }
        }
        val vault = runCatching { Injekt.get<com.shinku.reader.data.ai.AiKeyVaultStore>() }.getOrNull()
        val hasVaultGeminiKeys = vault?.listMetadata()?.any { it.provider == "gemini" } == true
        if (apiKey.isBlank() && !hasVaultGeminiKeys) return null
        return ReaderTranslationProvider("gemini|$model", "Google Gemini (generativelanguage.googleapis.com)") { prompt ->
            val attemptedIds = mutableSetOf<String>()
            while (true) {
                val activeVaultEntry = vault?.resolveActiveSecret("gemini")
                    ?.takeIf { (meta, _) -> meta.id !in attemptedIds }
                val effectiveKey = activeVaultEntry?.second ?: apiKey
                if (effectiveKey.isBlank()) error("Cloud AI request failed")
                try {
                    return@ReaderTranslationProvider GeminiApi(readerContextClient).generateText(prompt, effectiveKey, model).text
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val keyId = activeVaultEntry?.first?.id
                    val msg = e.message.orEmpty()
                    if (keyId != null && vault != null) {
                        attemptedIds.add(keyId)
                        when {
                            msg.contains("429") || msg.contains("quota", ignoreCase = true) -> {
                                vault.markQuotaExhausted(keyId)
                                continue
                            }
                            msg.contains("401") || msg.contains("403") -> {
                                vault.markInvalid(keyId)
                                continue
                            }
                        }
                    }
                    error("Cloud AI request failed")
                }
            }
            @Suppress("UNREACHABLE_CODE")
            error("Cloud AI request failed")
        }
    }

    private suspend fun sendContext(
        prompt: RemoteAiPrompt,
        apiKey: String,
        model: String,
        authorize: AuthorizeAiContext,
    ): String {
        val provider = readerTranslationProvider(apiKey, model) ?: error("No cloud AI provider is configured")
        return sendApprovedAiContext(provider.destination, prompt, authorize, provider.send)
    }

    internal suspend fun translateBlocks(
        blocks: List<TranslationBlockInput>,
        targetLanguage: String,
        sourceLanguage: String = "Auto-Detect",
        glossary: TranslationGlossary = TranslationGlossary(),
        provider: ReaderTranslationProvider,
        authorize: AuthorizeAiContext,
    ): List<TranslationBlockOutput> {
        if (blocks.isEmpty()) return emptyList()
        val blocksJson = json.encodeToString(blocks.map { it.copy(text = sanitizeReaderTranslationText(it.text)) })

        val translationContext = if (sourceLanguage == "Auto-Detect") {
            "to ${sanitizeReaderTranslationText(targetLanguage)}"
        } else {
            "from ${sanitizeReaderTranslationText(sourceLanguage)} to ${sanitizeReaderTranslationText(targetLanguage)}"
        }
        val instructions = """
            You are an expert manga/manhwa scanlation translator and typesetter. Translate the following OCR text blocks $translationContext.
            Guidelines:
            1. The input comes from optical character recognition (OCR) of speech bubbles; silently infer and heal minor OCR character mistakes or broken words using the surrounding dialogue context.
            2. Keep translations natural, punchy, and concise so they fit comfortably inside comic speech balloons without wordy filler.
            3. Preserve character voice, honorifics/terminology where appropriate for the series, and dramatic tone.
            4. Return ONLY a valid JSON array of objects with the exact same integer "id" and translated "text" (no markdown code fences or commentary).
        """.trimIndent()

        val prompt = RemoteAiPrompt(
            instructions,
            mapOf(RemoteAiContext.TRANSLATION_INPUT to "${glossary.cloudInstructions(blocks)}\nInput:\n$blocksJson"),
        )
        val resultText = sendApprovedAiContext(provider.destination, prompt, authorize, provider.send)

        val cleanResult = resultText
            .replace("```json", "")
            .replace("```", "")
            .trim()

        return try {
            val start = cleanResult.indexOf("[")
            val end = cleanResult.lastIndexOf("]") + 1
            if (start != -1 && end > start) {
                val jsonArrayStr = cleanResult.substring(start, end)
                try {
                    val element = json.parseToJsonElement(jsonArrayStr)
                    val outputs = element.jsonArray.mapNotNull { item ->
                        try {
                            val obj = item.jsonObject
                            val id = obj["id"]?.jsonPrimitive?.content?.toIntOrNull() ?: return@mapNotNull null
                            val text = obj["text"]?.jsonPrimitive?.content ?: return@mapNotNull null
                            TranslationBlockOutput(id, text.trim())
                        } catch (_: Exception) {
                            null
                        }
                    }
                    if (outputs.isNotEmpty()) {
                        return outputs
                    }
                } catch (_: Exception) {
                }
            }

            // Fallback Regex: handle quotes and any property ordering
            val regex = Regex("""\{\s*"id"\s*:\s*"?(\d+)"?\s*,\s*"text"\s*:\s*"((?:[^"\\]|\\.)*)"""")
            val regexReversed = Regex("""\{\s*"text"\s*:\s*"((?:[^"\\]|\\.)*)"\s*,\s*"id"\s*:\s*"?(\d+)"?""")
            var parsed = regex.findAll(cleanResult).map { match ->
                val id = match.groupValues[1].toInt()
                val text = match.groupValues[2]
                    .replace("\\\"", "\"")
                    .replace("\\n", "\n")
                    .replace("\\\\", "\\")
                TranslationBlockOutput(id, text.trim())
            }.toList()

            if (parsed.isEmpty()) {
                parsed = regexReversed.findAll(cleanResult).map { match ->
                    val text = match.groupValues[1]
                        .replace("\\\"", "\"")
                        .replace("\\n", "\n")
                        .replace("\\\\", "\\")
                    val id = match.groupValues[2].toInt()
                    TranslationBlockOutput(id, text.trim())
                }.toList()
            }

            if (parsed.isNotEmpty()) {
                parsed
            } else {
                error("Invalid translation response")
            }
        } catch (_: Exception) {
            error("Invalid translation response")
        }
    }

    internal suspend fun enrichMetadata(
        title: String,
        currentDescription: String,
        apiKey: String,
        model: String,
        authorize: AuthorizeAiContext,
    ): EnrichedMetadata? {
        return withIOContext {
            if (!shinkuPreferences.isAiConfigured() && apiKey.isBlank()) return@withIOContext null
            try {
                val prompt = """
                    You are a manga librarian. Enrich the metadata based on the supplied title and description.

                    Return ONLY a JSON object with:
                    1. "description": A high-quality, professional, and engaging summary in English.
                    2. "genres": A list of relevant genre tags (e.g., ["Action", "Psychological"]).
                    3. "tags": A list of specific content tags (e.g., ["Time Travel", "Gore", "Romance"]).

                    JSON format:
                    {"description": "...", "genres": ["...", "..."], "tags": ["...", "..."]}
                """.trimIndent()

                val text = sendContext(
                    RemoteAiPrompt(
                        prompt,
                        mapOf(RemoteAiContext.SERIES_DETAILS to "Series: $title\nDescription: $currentDescription"),
                        required = setOf(RemoteAiContext.SERIES_DETAILS),
                    ),
                    apiKey, model, authorize,
                )
                val start = text.indexOf("{")
                val end = text.lastIndexOf("}") + 1
                if (start != -1 && end > start) {
                    val jsonStr = text.substring(start, end)
                    json.decodeFromString<EnrichedMetadata>(jsonStr)
                } else {
                    null
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
        }
    }

    internal suspend fun getForYouRecommendations(
        historyTitles: List<String>,
        topGenres: List<String>,
        apiKey: String,
        model: String,
        authorize: AuthorizeAiContext,
    ): List<String> {
        val sections = buildMap {
            if (historyTitles.isNotEmpty()) put(RemoteAiContext.READING_HISTORY, "Recent titles: ${historyTitles.joinToString(", ")}")
            if (topGenres.isNotEmpty()) put(RemoteAiContext.GENRE_PREFERENCES, "Favorite genres: ${topGenres.joinToString(", ")}")
        }
        val prompt = RemoteAiPrompt(
            "Suggest up to 10 real manga titles using the supplied preferences. Return only a JSON array of titles.",
            sections,
        )

        return withIOContext { parseTitles(sendContext(prompt, apiKey, model, authorize)) }
    }

    internal suspend fun getChapterRecap(
        title: String,
        chapterNames: List<String>,
        apiKey: String,
        model: String,
        synopsis: String? = null,
        author: String? = null,
        genres: List<String>? = null,
        originalTitle: String? = null,
        authorize: AuthorizeAiContext,
    ): String {
        val cleanTitle = cleanMangaTitle(title)
        val cacheKey = "${cleanTitle.trim()}::${chapterNames.joinToString(",")}::${author.orEmpty()}::${synopsis?.hashCode() ?: 0}"
        recapCache[cacheKey]?.let { return it }

        val seriesDetails = buildString {
            appendLine("Series Title: \"$cleanTitle\"")
            if (!originalTitle.isNullOrBlank() && originalTitle != cleanTitle && originalTitle != title) {
                appendLine("Alternative / Original Title: \"$originalTitle\"")
            }
            if (!author.isNullOrBlank()) {
                appendLine("Author / Creator: $author")
            }
            if (!genres.isNullOrEmpty()) {
                appendLine("Genres: ${genres.joinToString(", ")}")
            }
            if (!synopsis.isNullOrBlank()) {
                appendLine("Official Synopsis / Premise: ${synopsis.trim().take(1000)}")
            }
        }
        val sections = mapOf(
            RemoteAiContext.SERIES_DETAILS to seriesDetails,
            RemoteAiContext.READING_HISTORY to "Read chapters: ${chapterNames.joinToString(", ")}",
        )
        val prompt = RemoteAiPrompt(
            "Summarize the specified series up to the supplied read chapters in under three English paragraphs. " +
                "Avoid later spoilers. If you cannot identify the series or the chapters, say so.",
            sections,
            required = sections.keys,
        )
        val result = sendContext(prompt, apiKey, model, authorize)
        if (!result.startsWith("Error:")) {
            recapCache[cacheKey] = result
        }
        return result
    }

    @kotlinx.serialization.Serializable
    data class EnrichedMetadata(
        val description: String,
        val genres: List<String>,
        val tags: List<String> = emptyList(),
    )

    suspend fun searchByImage(base64Image: String, apiKey: String, model: String): List<String> = withIOContext {
        try {
            val response = com.shinku.reader.domain.ai.GeminiApi(networkHelper.client).generateImageText(
                "Identify the manga in this image. Return ONLY a JSON array of up to 5 real manga titles that match this image or its style.",
                base64Image, apiKey, model,
            )
            parseTitles(response.text)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private suspend fun callGeminiForText(prompt: String, apiKey: String, model: String): String = withIOContext {
        val activeEngine = aiEngineRegistry.getActiveEngine()
        if (activeEngine.id == "openai_compatible" && activeEngine.isAvailable) {
            val result = activeEngine.generateText(prompt)
            if (result.isSuccess) return@withIOContext result.getOrThrow()
            if (apiKey.isBlank()) return@withIOContext "Error: ${result.exceptionOrNull()?.message ?: "Unknown error"}"
        }
        try {
            com.shinku.reader.domain.ai.GeminiApi(networkHelper.client).generateText(prompt, apiKey, model).text
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            "Error: ${e.message ?: "Gemini request failed"}"
        }
    }

    private fun callGemini(query: String, apiKey: String, model: String): List<String> {
        val prompt = """
            You are a manga discovery expert. Based on the following user description, provide a list of up to 10 real manga titles that match the "vibe".
            User Description: "$query"
            Return ONLY a JSON array of strings containing the titles. No extra text.
            Example: ["Title 1", "Title 2"]
        """.trimIndent()
        val activeEngine = aiEngineRegistry.getActiveEngine()
        if (activeEngine.id == "openai_compatible" && activeEngine.isAvailable) {
            val result = kotlinx.coroutines.runBlocking { activeEngine.generateTitles(prompt) }
            if (result.isSuccess && result.getOrThrow().isNotEmpty()) return result.getOrThrow()
        }
        return try {
            parseTitles(com.shinku.reader.domain.ai.GeminiApi(networkHelper.client).generateText(prompt, apiKey, model).text)
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseTitles(text: String): List<String> {
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']') + 1
        return if (start >= 0 && end > start) json.decodeFromString<List<String>>(text.substring(start, end)) else emptyList()
    }
}
