package com.shinku.reader.data.translation

import com.shinku.reader.core.common.preference.Preference
import com.shinku.reader.core.common.preference.PreferenceStore
import com.shinku.reader.domain.translation.OcrTranslationProfileResolver
import com.shinku.reader.domain.translation.OcrTranslationProfileSet
import com.shinku.reader.domain.translation.OcrTranslationRule
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Persists per-manga and per-language-pair OCR & translation preferences (#144).
 */
class OcrTranslationProfileStore(
    preferenceStore: PreferenceStore,
) {
    private val rawPref: Preference<String> = preferenceStore.getString(
        key = "shinku_ocr_translation_profiles_json",
        defaultValue = "",
    )

    fun get(): OcrTranslationProfileSet {
        val raw = rawPref.get()
        if (raw.isBlank()) return OcrTranslationProfileSet()
        return OcrTranslationProfileResolver.importJson(raw).getOrElse { OcrTranslationProfileSet() }
    }

    fun changes(): Flow<OcrTranslationProfileSet> = rawPref.changes().map { raw ->
        if (raw.isBlank()) {
            OcrTranslationProfileSet()
        } else {
            OcrTranslationProfileResolver.importJson(raw).getOrElse { OcrTranslationProfileSet() }
        }
    }

    fun setMangaRule(mangaId: Long, rule: OcrTranslationRule) {
        val current = get()
        val updated = if (rule.isEmpty) {
            current.copy(mangaRules = current.mangaRules - mangaId)
        } else {
            current.copy(mangaRules = current.mangaRules + (mangaId to rule))
        }
        save(updated)
    }

    fun removeMangaRule(mangaId: Long) {
        val current = get()
        save(current.copy(mangaRules = current.mangaRules - mangaId))
    }

    fun setLanguagePairRule(sourceLanguage: String, targetLanguage: String, rule: OcrTranslationRule) {
        val key = OcrTranslationProfileResolver.pairKey(sourceLanguage, targetLanguage)
        val current = get()
        val updated = if (rule.isEmpty) {
            current.copy(languagePairRules = current.languagePairRules - key)
        } else {
            current.copy(languagePairRules = current.languagePairRules + (key to rule))
        }
        save(updated)
    }

    fun removeLanguagePairRule(pairKey: String) {
        val current = get()
        save(current.copy(languagePairRules = current.languagePairRules - pairKey))
    }

    fun clearAll() {
        rawPref.set("")
    }

    private fun save(profileSet: OcrTranslationProfileSet) {
        if (profileSet.mangaRules.isEmpty() && profileSet.languagePairRules.isEmpty()) {
            rawPref.set("")
        } else {
            rawPref.set(OcrTranslationProfileResolver.exportJson(profileSet))
        }
    }
}
