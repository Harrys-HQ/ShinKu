package com.shinku.reader.ui.browse.feed

import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.ui.library.LibraryDuplicateScanner
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlin.math.exp
import kotlin.math.ln
import kotlin.random.Random

enum class SuggestionType {
    FRANCHISE,
    SIMILARITY,
    SOURCE,
    TAG,
}

enum class FeedSortOrder(val prefValue: String, val label: String) {
    RELEVANCE("relevance", "Personal Score"),
    LIBRARY_TREND("library_trend", "Trend in Your Library"),
    TITLE_ASC("title_asc", "Title (A–Z)"),
    SEEDED_RANDOM("seeded_random", "Shuffle (Daily Seed)"),
    ;

    companion object {
        fun fromPref(value: String): FeedSortOrder {
            return entries.firstOrNull { it.prefValue == value } ?: RELEVANCE
        }
    }
}

data class RecommendationWeights(
    val franchise: Double = 3.0,
    val similarity: Double = 2.5,
    val tag: Double = 1.8,
    val source: Double = 1.2,
    val halfLifeDays: Double = 30.0,
)

data class SuggestionSection(
    val type: SuggestionType,
    val titles: ImmutableList<Manga>,
    val reasons: Map<Long, String> = emptyMap(),
    val summaryReason: String? = null,
)

private const val MILLIS_PER_DAY = 86_400_000.0

internal fun recencyDecay(daysAgo: Double, halfLifeDays: Double): Double {
    if (daysAgo <= 0.0 || halfLifeDays <= 0.0) return 1.0
    return exp(-ln(2.0) * daysAgo / halfLifeDays)
}

internal fun sortFeedTitles(
    titles: List<Manga>,
    order: FeedSortOrder,
    scores: Map<Long, Double> = emptyMap(),
    seed: Long = 0L,
): List<Manga> {
    return when (order) {
        FeedSortOrder.RELEVANCE -> titles.sortedWith(
            compareByDescending<Manga> { scores[it.id] ?: 0.0 }.thenBy { it.title.lowercase() },
        )
        FeedSortOrder.LIBRARY_TREND -> titles.sortedWith(
            compareByDescending<Manga> { scores[it.id] ?: 0.0 }
                .thenByDescending { it.dateAdded }
                .thenBy { it.title.lowercase() },
        )
        FeedSortOrder.TITLE_ASC -> titles.sortedBy { it.title.lowercase() }
        FeedSortOrder.SEEDED_RANDOM -> titles.shuffled(Random(seed))
    }
}

internal fun personalizedSections(
    candidates: List<Manga>,
    library: List<Manga>,
    readingHistory: List<Manga>,
    preferredTags: List<String>,
    identities: Map<Long, Long>,
    weights: RecommendationWeights = RecommendationWeights(),
    sortOrder: FeedSortOrder = FeedSortOrder.RELEVANCE,
    nowMs: Long = System.currentTimeMillis(),
    seed: Long = nowMs / MILLIS_PER_DAY.toLong(),
): ImmutableList<SuggestionSection> {
    val libraryIdentities = library.mapTo(hashSetOf()) { identities[it.id] ?: it.id }
    val libraryTitles = library.mapTo(hashSetOf()) { LibraryDuplicateScanner.normalizeTitle(it.title) }
    val completedSeries = readingHistory.filter {
        it.status.toInt() == SManga.COMPLETED || it.status.toInt() == SManga.PUBLISHING_FINISHED
    }
    val anchors = (completedSeries + readingHistory).distinctBy { it.id }.take(12)
    val anchorDecays = anchors.associate { anchor ->
        val daysAgo = if (anchor.lastModifiedAt > 0L) {
            (nowMs - anchor.lastModifiedAt).coerceAtLeast(0L) / MILLIS_PER_DAY
        } else {
            0.0
        }
        anchor.id to recencyDecay(daysAgo, weights.halfLifeDays)
    }
    val sourceAnchors = anchors.groupBy { it.source }
    val tags = preferredTags.mapTo(hashSetOf()) { it.lowercase() }
    val anchorsWithTags = anchors.map { it to it.genre.orEmpty().mapTo(hashSetOf()) { tag -> tag.lowercase() } }

    val sections = linkedMapOf<SuggestionType, MutableList<Manga>>()
    val scores = hashMapOf<Long, Double>()
    val reasons = hashMapOf<Long, String>()
    val seen = hashSetOf<Long>()

    candidates.forEach { manga ->
        val id = identities[manga.id] ?: manga.id
        val title = LibraryDuplicateScanner.normalizeTitle(manga.title)
        if (manga.favorite || id in libraryIdentities || title in libraryTitles || !seen.add(id)) return@forEach
        val author = manga.author?.takeIf(String::isNotBlank)
        val genres = manga.genre.orEmpty().mapTo(hashSetOf()) { it.lowercase() }

        val franchiseAnchor = if (author != null) {
            anchors.firstOrNull {
                author.equals(it.author, ignoreCase = true) &&
                    franchiseName(title) == franchiseName(LibraryDuplicateScanner.normalizeTitle(it.title))
            }
        } else {
            null
        }

        val similarityMatch = anchorsWithTags.firstOrNull { (anchor, anchorGenres) ->
            (author != null && author.equals(anchor.author, ignoreCase = true)) ||
                genres.count { it in anchorGenres } >= 2
        }

        val matchedTag = manga.genre.orEmpty().firstOrNull { it.lowercase() in tags }
        val sourceAnchor = sourceAnchors[manga.source]?.firstOrNull()

        val (type, score, reason) = when {
            franchiseAnchor != null -> {
                val decay = anchorDecays[franchiseAnchor.id] ?: 1.0
                Triple(
                    SuggestionType.FRANCHISE,
                    weights.franchise * decay,
                    "Same franchise as ${franchiseAnchor.title}",
                )
            }
            similarityMatch != null -> {
                val (anchor, anchorGenres) = similarityMatch
                val decay = anchorDecays[anchor.id] ?: 1.0
                val shared = manga.genre.orEmpty().filter { it.lowercase() in anchorGenres }
                val why = if (author != null && author.equals(anchor.author, ignoreCase = true)) {
                    "Same author as ${anchor.title}"
                } else {
                    "Shares ${shared.take(2).joinToString(", ")} with ${anchor.title}"
                }
                Triple(
                    SuggestionType.SIMILARITY,
                    weights.similarity * (1.0 + shared.size * 0.15) * decay,
                    why,
                )
            }
            matchedTag != null -> {
                Triple(
                    SuggestionType.TAG,
                    weights.tag,
                    "Matches your top tag: $matchedTag",
                )
            }
            sourceAnchor != null -> {
                val decay = anchorDecays[sourceAnchor.id] ?: 1.0
                Triple(
                    SuggestionType.SOURCE,
                    weights.source * decay,
                    "From a source you actively read (${sourceAnchor.title})",
                )
            }
            else -> return@forEach
        }

        scores[manga.id] = score
        reasons[manga.id] = reason
        sections.getOrPut(type, ::mutableListOf).add(manga)
    }

    return SuggestionType.entries.mapNotNull { type ->
        val raw = sections[type] ?: return@mapNotNull null
        val sorted = sortFeedTitles(raw, sortOrder, scores, seed).take(12).toImmutableList()
        val sectionReasons = sorted.associate { it.id to (reasons[it.id] ?: "") }.filterValues { it.isNotEmpty() }
        val summary = sorted.firstOrNull()?.let { reasons[it.id] }
        SuggestionSection(
            type = type,
            titles = sorted,
            reasons = sectionReasons,
            summaryReason = summary,
        )
    }.toImmutableList()
}

private fun franchiseName(title: String): String =
    title.substringBefore(':').substringBefore(" - ").trim()
