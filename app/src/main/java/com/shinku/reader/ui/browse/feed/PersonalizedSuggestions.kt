package com.shinku.reader.ui.browse.feed

import com.shinku.reader.domain.manga.model.Manga
import com.shinku.reader.ui.library.LibraryDuplicateScanner
import eu.kanade.tachiyomi.source.model.SManga
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList

enum class SuggestionType {
    FRANCHISE,
    SIMILARITY,
    SOURCE,
    TAG,
}

data class SuggestionSection(val type: SuggestionType, val titles: ImmutableList<Manga>)

internal fun personalizedSections(
    candidates: List<Manga>,
    library: List<Manga>,
    readingHistory: List<Manga>,
    preferredTags: List<String>,
    identities: Map<Long, Long>,
): ImmutableList<SuggestionSection> {
    val libraryIdentities = library.mapTo(hashSetOf()) { identities[it.id] ?: it.id }
    val libraryTitles = library.mapTo(hashSetOf()) { LibraryDuplicateScanner.normalizeTitle(it.title) }
    val completedSeries = readingHistory.filter {
        it.status.toInt() == SManga.COMPLETED || it.status.toInt() == SManga.PUBLISHING_FINISHED
    }
    val anchors = (completedSeries + readingHistory).distinctBy { it.id }.take(12)
    val sourceIds = anchors.mapTo(hashSetOf()) { it.source }
    val tags = preferredTags.mapTo(hashSetOf()) { it.lowercase() }
    val anchorsWithTags = anchors.map { it to it.genre.orEmpty().mapTo(hashSetOf()) { tag -> tag.lowercase() } }
    val sections = linkedMapOf<SuggestionType, MutableList<Manga>>()
    val seen = hashSetOf<Long>()
    candidates.forEach { manga ->
        val id = identities[manga.id] ?: manga.id
        val title = LibraryDuplicateScanner.normalizeTitle(manga.title)
        if (manga.favorite || id in libraryIdentities || title in libraryTitles || !seen.add(id)) return@forEach
        val author = manga.author?.takeIf(String::isNotBlank)
        val genres = manga.genre.orEmpty().mapTo(hashSetOf()) { it.lowercase() }
        val type = when {
            author != null && anchors.any {
                author.equals(it.author, ignoreCase = true) &&
                    franchiseName(title) == franchiseName(LibraryDuplicateScanner.normalizeTitle(it.title))
            } -> SuggestionType.FRANCHISE
            anchorsWithTags.any { (anchor, anchorGenres) ->
                (author != null && author.equals(anchor.author, ignoreCase = true)) ||
                    genres.count { it in anchorGenres } >= 2
            } -> SuggestionType.SIMILARITY
            genres.any { it in tags } -> SuggestionType.TAG
            manga.source in sourceIds -> SuggestionType.SOURCE
            else -> return@forEach
        }
        sections.getOrPut(type, ::mutableListOf).add(manga)
    }
    return SuggestionType.entries.mapNotNull { type ->
        sections[type]?.take(12)?.toImmutableList()?.let { SuggestionSection(type, it) }
    }.toImmutableList()
}

private fun franchiseName(title: String): String =
    title.substringBefore(':').substringBefore(" - ").trim()
