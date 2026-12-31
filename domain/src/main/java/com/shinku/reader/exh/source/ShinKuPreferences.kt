package com.shinku.reader.exh.source

import com.shinku.reader.core.common.preference.Preference
import com.shinku.reader.core.common.preference.PreferenceStore
import com.shinku.reader.core.common.preference.getEnum
import com.shinku.reader.domain.manga.model.IgnoredDuplicatePair
import com.shinku.reader.domain.manga.model.Manga

class ShinKuPreferences(
    private val preferenceStore: PreferenceStore,
) {
    fun geminiApiKey() = preferenceStore.getString("pref_gemini_api_key", "")

    fun geminiModel() = preferenceStore.getString("pref_gemini_model", "auto")

    fun translationTargetLanguage() = preferenceStore.getString("pref_translation_target_language", "English")

    fun translationSourceLanguage() = preferenceStore.getString("pref_translation_source_language", "Auto-Detect")

    fun translationGlossary(mangaId: Long) = preferenceStore.getString(Preference.privateKey("reader_glossary_$mangaId"), "")

    fun liveTranslation() = preferenceStore.getBoolean("pref_live_translation", false)

    fun atmosphericAudio() = preferenceStore.getBoolean("pref_atmospheric_audio", false)

    fun atmosphericAudioVolume() = preferenceStore.getInt("pref_atmospheric_audio_volume", 30)

    fun atmosphericAudioHostUrl() = preferenceStore.getString(
        "pref_atmospheric_audio_host_url",
        "https://raw.githubusercontent.com/Harrys-HQ/ShinKu-Assets/main/audio/atmosphere/",
    )

    fun atmosphericAudioOverride() = preferenceStore.getString("pref_atmospheric_audio_override", "auto")

    fun moodLighting() = preferenceStore.getBoolean("pref_mood_lighting", false)

    fun backdropBlur() = preferenceStore.getBoolean("pref_backdrop_blur", false)

    fun hapticFeedback() = preferenceStore.getBoolean("pref_haptic_feedback", false)

    fun predictiveLoading() = preferenceStore.getBoolean("pref_predictive_loading", false)

    fun aiUpscaling() = preferenceStore.getBoolean("pref_ai_upscaling", false)

    fun aiUpscalingLevel() = preferenceStore.getEnum(
        "pref_ai_upscaling_level",
        com.shinku.reader.domain.reader.UpscalingLevel.BALANCED,
    )

    fun adaptiveNightRead() = preferenceStore.getBoolean("pref_adaptive_night_read", false)

    fun adaptiveMeteredDataSaver() = preferenceStore.getBoolean("pref_adaptive_metered_data_saver", false)

    fun adaptiveBatterySaverCap() = preferenceStore.getBoolean("pref_adaptive_battery_saver_cap", false)

    fun aiEngineProvider() = preferenceStore.getString("pref_ai_engine_provider", "auto")

    fun openRouterApiKey() = preferenceStore.getString("pref_openrouter_api_key", "")

    fun openRouterModel() = preferenceStore.getString("pref_openrouter_model", "auto")

    fun openAiApiKey() = preferenceStore.getString("pref_openai_api_key", "")

    fun openAiBaseUrl() = preferenceStore.getString("pref_openai_base_url", "https://api.openai.com/v1")

    fun openAiModel() = preferenceStore.getString("pref_openai_model", "auto")

    fun deepSeekApiKey() = preferenceStore.getString("pref_deepseek_api_key", "")

    fun deepSeekModel() = preferenceStore.getString("pref_deepseek_model", "auto")

    fun groqApiKey() = preferenceStore.getString("pref_groq_api_key", "")

    fun groqModel() = preferenceStore.getString("pref_groq_model", "auto")

    fun customAiApiKey() = preferenceStore.getString("pref_custom_ai_api_key", "")

    fun customAiModel() = preferenceStore.getString("pref_custom_ai_model", "auto")

    fun translationEngine() = preferenceStore.getString("pref_translation_engine", "auto")

    fun readerNickname() = preferenceStore.getString("pref_reader_nickname", "")

    fun readerAvatarUri() = preferenceStore.getString("pref_reader_avatar_uri", "")

    fun equippedBadgeTitle() = preferenceStore.getString("pref_equipped_badge_title", "")

    fun streakShieldCount() = preferenceStore.getInt("pref_streak_shield_count", 1)

    fun lastDailyCheckInDate() = preferenceStore.getString("pref_sanctuary_daily_checkin_date", "")

    fun dailyCheckInDates() = preferenceStore.getStringSet("pref_sanctuary_daily_checkin_dates", emptySet())

    fun streakReminderEnabled() = preferenceStore.getBoolean("pref_sanctuary_streak_reminder", false)

    fun lastStreakReminderDate() = preferenceStore.getString("pref_sanctuary_last_streak_reminder_date", "")

    fun lastSeenLevel() = preferenceStore.getInt("pref_sanctuary_last_seen_level", 0)

    fun seenBadgeIds() = preferenceStore.getStringSet("pref_sanctuary_seen_badge_ids", emptySet())

    fun feedSourceFilter() = preferenceStore.getString("pref_feed_source_filter", "all")

    fun feedLanguageFilter() = preferenceStore.getString(
        "pref_feed_language_filter",
        java.util.Locale.getDefault().language.ifBlank { "all" },
    )

    fun feedShowSourceFeeds() = preferenceStore.getBoolean("pref_feed_show_source_feeds", true)

    fun feedSafeMode() = preferenceStore.getString("pref_feed_safe_mode", "off")

    fun feedMediaTypeFilter() = preferenceStore.getString("pref_feed_media_type", "all")

    fun feedIncludeNoData() = preferenceStore.getBoolean("pref_feed_include_no_data", true)

    fun feedHideAiDeclared() = preferenceStore.getBoolean("pref_feed_hide_ai_declared", false)

    fun feedSortOrder() = preferenceStore.getString("pref_feed_sort_order", "relevance")

    fun feedRecHalfLifeDays() = preferenceStore.getInt("pref_feed_rec_half_life_days", 30)

    fun showHeroJumpBack() = preferenceStore.getBoolean("pref_show_hero_jump_back", true)

    fun autoHideBottomBar() = preferenceStore.getBoolean("pref_auto_hide_bottom_bar", true)

    fun autoTranslateChapterOnOpen() = preferenceStore.getBoolean("pref_auto_translate_chapter_on_open", false)

    fun dynamicLibraryTheme() = preferenceStore.getBoolean("pref_dynamic_library_theme", true)

    fun dynamicLibrarySeedColor() = preferenceStore.getInt("pref_dynamic_library_seed_color", 0)

    fun enableLibraryMergeGroups() = preferenceStore.getBoolean("pref_enable_library_merge_groups", true)

    fun mangaManualUnmerges() = preferenceStore.getStringSet("pref_manga_manual_unmerges", emptySet())

    fun isManualUnmerge(first: Manga, second: Manga): Boolean =
        IgnoredDuplicatePair.contains(mangaManualUnmerges().get(), first, second)

    fun addManualUnmerge(first: Manga, second: Manga) {
        addManualUnmerges(listOf(first, second))
    }

    @Synchronized
    fun addManualUnmerges(manga: Collection<Manga>) {
        val identities = manga.map(IgnoredDuplicatePair::identity).distinct()
        if (identities.size < 2) return
        val updated = mangaManualUnmerges().get().toMutableSet()
        for (i in 0 until identities.size) {
            for (j in i + 1 until identities.size) {
                updated.add(IgnoredDuplicatePair.key(identities[i], identities[j]))
            }
        }
        mangaManualUnmerges().set(updated)
    }

    @Synchronized
    fun upgradeManualUnmerges(mangaById: Map<Long, Manga>) {
        val stored = mangaManualUnmerges().get()
        val updated = stored.mapTo(mutableSetOf()) { value ->
            val ids = IgnoredDuplicatePair.legacyIds(value) ?: return@mapTo value
            val first = mangaById[ids.first] ?: return@mapTo value
            val second = mangaById[ids.second] ?: return@mapTo value
            IgnoredDuplicatePair.key(IgnoredDuplicatePair.identity(first), IgnoredDuplicatePair.identity(second))
        }
        if (updated != stored) mangaManualUnmerges().set(updated)
    }

    @Synchronized
    fun clearManualUnmerges() {
        mangaManualUnmerges().set(emptySet())
    }

    fun isAiConfigured(): Boolean {
        return when (aiEngineProvider().get()) {
            "openrouter" -> openRouterApiKey().get().isNotBlank()
            "deepseek" -> deepSeekApiKey().get().isNotBlank()
            "groq" -> groqApiKey().get().isNotBlank()
            "openai" -> openAiApiKey().get().isNotBlank()
            "custom" -> openAiBaseUrl().get().isNotBlank()
            "cloud" -> geminiApiKey().get().isNotBlank()
            else -> geminiApiKey().get().isNotBlank() ||
                openRouterApiKey().get().isNotBlank() ||
                openAiApiKey().get().isNotBlank() ||
                deepSeekApiKey().get().isNotBlank() ||
                groqApiKey().get().isNotBlank()
        }
    }
}
