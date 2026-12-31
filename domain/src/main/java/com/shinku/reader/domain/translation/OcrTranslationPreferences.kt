package com.shinku.reader.domain.translation

import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Persistent OCR and translation preferences (#144) scoped per-manga or per-language-pair.
 */
@Serializable
data class OcrTranslationRule(
    val engine: String = "",
    val sourceLanguage: String = "",
    val targetLanguage: String = "",
    val autoTranslate: Boolean = false,
    val skipConfirmation: Boolean = false,
) {
    val isEmpty: Boolean
        get() = engine.isBlank() &&
            sourceLanguage.isBlank() &&
            targetLanguage.isBlank() &&
            !autoTranslate &&
            !skipConfirmation
}

@Serializable
data class OcrTranslationProfileSet(
    val mangaRules: Map<Long, OcrTranslationRule> = emptyMap(),
    val languagePairRules: Map<String, OcrTranslationRule> = emptyMap(),
)

data class ResolvedTranslationConfig(
    val engine: String,
    val sourceLanguage: String,
    val targetLanguage: String,
    val autoTranslate: Boolean,
    val skipConfirmation: Boolean,
    val matchedScope: String,
)

object OcrTranslationProfileResolver {

    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    fun pairKey(sourceLanguage: String, targetLanguage: String): String =
        "${sourceLanguage.trim().lowercase()}->${targetLanguage.trim().lowercase()}"

    /**
     * Resolves effective OCR/translation settings in priority order:
     * per-manga rule > language-pair rule > global defaults.
     */
    fun resolve(
        profileSet: OcrTranslationProfileSet,
        mangaId: Long?,
        globalEngine: String,
        globalSourceLang: String,
        globalTargetLang: String,
    ): ResolvedTranslationConfig {
        val mangaRule = mangaId?.let { profileSet.mangaRules[it] }
        if (mangaRule != null && !mangaRule.isEmpty) {
            return ResolvedTranslationConfig(
                engine = mangaRule.engine.ifBlank { globalEngine },
                sourceLanguage = mangaRule.sourceLanguage.ifBlank { globalSourceLang },
                targetLanguage = mangaRule.targetLanguage.ifBlank { globalTargetLang },
                autoTranslate = mangaRule.autoTranslate,
                skipConfirmation = mangaRule.skipConfirmation,
                matchedScope = "manga:$mangaId",
            )
        }

        val pairKey = pairKey(globalSourceLang, globalTargetLang)
        val pairRule = profileSet.languagePairRules[pairKey]
        if (pairRule != null && !pairRule.isEmpty) {
            return ResolvedTranslationConfig(
                engine = pairRule.engine.ifBlank { globalEngine },
                sourceLanguage = pairRule.sourceLanguage.ifBlank { globalSourceLang },
                targetLanguage = pairRule.targetLanguage.ifBlank { globalTargetLang },
                autoTranslate = pairRule.autoTranslate,
                skipConfirmation = pairRule.skipConfirmation,
                matchedScope = "pair:$pairKey",
            )
        }

        return ResolvedTranslationConfig(
            engine = globalEngine,
            sourceLanguage = globalSourceLang,
            targetLanguage = globalTargetLang,
            autoTranslate = false,
            skipConfirmation = false,
            matchedScope = "global",
        )
    }

    fun exportJson(profileSet: OcrTranslationProfileSet): String =
        json.encodeToString(profileSet)

    fun importJson(raw: String): Result<OcrTranslationProfileSet> = runCatching {
        json.decodeFromString<OcrTranslationProfileSet>(raw)
    }
}
