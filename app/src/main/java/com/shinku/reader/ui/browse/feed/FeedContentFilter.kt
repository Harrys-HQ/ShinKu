package com.shinku.reader.ui.browse.feed

import com.shinku.reader.domain.manga.model.Manga as DomainManga

enum class SafeModePreset(val prefValue: String, val label: String) {
    OFF("off", "Off (All)"),
    MIXED("mixed", "Mixed (No Adult)"),
    SAFE("safe", "Safe"),
    ADULT_ONLY("adult_only", "Adult Only"),
    ;

    companion object {
        fun fromPref(value: String): SafeModePreset {
            return entries.firstOrNull { it.prefValue == value } ?: OFF
        }
    }
}

enum class MediaTypeFilter(val prefValue: String, val label: String) {
    ALL("all", "All"),
    MANGA("manga", "Manga"),
    MANHWA("manhwa", "Manhwa"),
    MANHUA("manhua", "Manhua"),
    WEBTOON("webtoon", "Webtoon"),
    NO_DATA("no_data", "No Data"),
    ;

    companion object {
        fun fromPref(value: String): MediaTypeFilter {
            return entries.firstOrNull { it.prefValue == value } ?: ALL
        }
    }
}

data class ContentFilterConfig(
    val safeMode: SafeModePreset = SafeModePreset.OFF,
    val mediaType: MediaTypeFilter = MediaTypeFilter.ALL,
    val includeNoData: Boolean = true,
    val hideAiDeclared: Boolean = false,
    val sortOrder: FeedSortOrder = FeedSortOrder.RELEVANCE,
    val userProfile: com.shinku.reader.domain.content.UserContentProfile = com.shinku.reader.domain.content.UserContentProfile(),
) {
    val isActive: Boolean
        get() = safeMode != SafeModePreset.OFF ||
            mediaType != MediaTypeFilter.ALL ||
            hideAiDeclared ||
            !userProfile.isEmpty
}

data class FilterPreviewStats(
    val totalLoaded: Int,
    val matchingCount: Int,
    val withMetadataCount: Int,
    val noDataCount: Int,
)

object FeedContentFilter {

    private val adultTags = setOf(
        "hentai",
        "pornographic",
        "erotica",
        "adult",
        "smut",
        "18+",
        "nsfw",
        "doujinshi",
        "sexual violence",
    )

    private val matureOrSuggestiveTags = setOf(
        "ecchi",
        "suggestive",
        "mature",
        "gore",
        "furry",
        "anthro",
    )

    private val aiDeclaredTags = setOf(
        "ai",
        "ai-generated",
        "ai generated",
        "ai art",
        "stable diffusion",
        "midjourney",
        "novelai",
    )

    private fun normalizeTags(genres: List<String>?): Set<String> {
        if (genres.isNullOrEmpty()) return emptySet()
        return genres
            .flatMap { it.split(",") }
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()
    }

    fun classifyMediaType(genres: List<String>?): MediaTypeFilter {
        val tags = normalizeTags(genres)
        if (tags.isEmpty()) return MediaTypeFilter.NO_DATA
        return when {
            tags.any { it.contains("manhwa") || it == "korean" } -> MediaTypeFilter.MANHWA
            tags.any { it.contains("manhua") || it == "chinese" } -> MediaTypeFilter.MANHUA
            tags.any { it.contains("webtoon") || it == "long strip" } -> MediaTypeFilter.WEBTOON
            tags.any { it.contains("manga") || it == "japanese" } -> MediaTypeFilter.MANGA
            else -> MediaTypeFilter.NO_DATA
        }
    }

    fun isDeclaredAdult(genres: List<String>?): Boolean {
        val tags = normalizeTags(genres)
        return tags.any { it in adultTags }
    }

    fun isDeclaredMatureOrSuggestive(genres: List<String>?): Boolean {
        val tags = normalizeTags(genres)
        return tags.any { it in matureOrSuggestiveTags }
    }

    fun isDeclaredAiGenerated(genres: List<String>?): Boolean {
        val tags = normalizeTags(genres)
        return tags.any { it in aiDeclaredTags }
    }

    fun matches(manga: DomainManga, config: ContentFilterConfig): Boolean {
        if (!config.isActive) return true

        val tags = normalizeTags(manga.genre)
        val hasMetadata = tags.isNotEmpty()

        if ((config.hideAiDeclared || config.userProfile.blockAiDeclared) && tags.any { it in aiDeclaredTags }) {
            return false
        }

        if (!config.userProfile.isEmpty) {
            val searchable = "${manga.title} ${manga.description.orEmpty()}"
            if (!com.shinku.reader.domain.content.UserContentProfileEvaluator.matches(config.userProfile, tags, searchable)) {
                return false
            }
        }

        val passesSafeMode = when (config.safeMode) {
            SafeModePreset.OFF -> true
            SafeModePreset.MIXED -> {
                if (!hasMetadata) {
                    config.includeNoData
                } else {
                    tags.none { it in adultTags }
                }
            }
            SafeModePreset.SAFE -> {
                if (!hasMetadata) {
                    config.includeNoData
                } else {
                    tags.none { it in adultTags || it in matureOrSuggestiveTags }
                }
            }
            SafeModePreset.ADULT_ONLY -> {
                if (!hasMetadata) {
                    config.includeNoData
                } else {
                    tags.any { it in adultTags }
                }
            }
        }
        if (!passesSafeMode) return false

        return when (config.mediaType) {
            MediaTypeFilter.ALL -> true
            MediaTypeFilter.NO_DATA -> classifyMediaType(manga.genre) == MediaTypeFilter.NO_DATA
            else -> {
                val detected = classifyMediaType(manga.genre)
                detected == config.mediaType || (detected == MediaTypeFilter.NO_DATA && config.includeNoData)
            }
        }
    }

    fun preview(loaded: List<DomainManga>, config: ContentFilterConfig): FilterPreviewStats {
        val unique = loaded.distinctBy {
            if (it.id > 0L) "id:${it.id}" else "src:${it.source}:${it.url}"
        }
        val withMeta = unique.count { normalizeTags(it.genre).isNotEmpty() }
        val noData = unique.size - withMeta
        val matching = if (!config.isActive) {
            unique.size
        } else {
            unique.count { matches(it, config) }
        }
        return FilterPreviewStats(
            totalLoaded = unique.size,
            matchingCount = matching,
            withMetadataCount = withMeta,
            noDataCount = noData,
        )
    }
}
