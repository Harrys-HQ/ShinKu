package com.shinku.reader.ui.library

import androidx.compose.runtime.Immutable
import com.shinku.reader.domain.library.model.LibraryManga
import com.shinku.reader.domain.manga.model.IgnoredDuplicatePair
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class DuplicateScanResult(
    val duplicateGroups: ImmutableList<DuplicateMangaGroup>,
    val ignoredDuplicateCount: Int,
)

@Immutable
data class DuplicateMangaGroup(
    val normalizedTitle: String,
    val displayTitle: String,
    val entries: ImmutableList<LibraryManga>,
    val mergeGroupIds: Set<Long>,
    val groupedMemberIds: Set<Long> = emptySet(),
)

object LibraryDuplicateScanner {
    private val multiWhitespaceRegex = Regex("\\s+")

    fun normalizeTitle(title: String): String {
        return title.trim().replace(multiWhitespaceRegex, " ").lowercase()
    }

    fun scan(
        libraryManga: List<LibraryManga>,
        memberships: Map<Long, Long>,
        manualUnmergePairs: Set<String> = emptySet(),
    ): DuplicateScanResult {
        val candidates = scanCandidates(libraryManga, memberships)
        if (manualUnmergePairs.isEmpty()) {
            return DuplicateScanResult(
                duplicateGroups = candidates.toImmutableList(),
                ignoredDuplicateCount = 0,
            )
        }
        val visible = mutableListOf<DuplicateMangaGroup>()
        var ignoredCount = 0
        for (group in candidates) {
            if (isGroupFullyIgnored(group.entries, memberships, manualUnmergePairs)) {
                ignoredCount++
            } else {
                visible.add(group)
            }
        }
        return DuplicateScanResult(
            duplicateGroups = visible.toImmutableList(),
            ignoredDuplicateCount = ignoredCount,
        )
    }

    suspend fun scanOffThread(
        libraryManga: List<LibraryManga>,
        memberships: Map<Long, Long>,
        manualUnmergePairs: Set<String> = emptySet(),
    ): DuplicateScanResult = withContext(Dispatchers.Default) {
        scan(libraryManga, memberships, manualUnmergePairs)
    }

    fun findDuplicateGroups(
        libraryManga: List<LibraryManga>,
        memberships: Map<Long, Long>,
        manualUnmergePairs: Set<String> = emptySet(),
    ): List<DuplicateMangaGroup> {
        return scanCandidates(libraryManga, memberships)
            .filterNot { isGroupFullyIgnored(it.entries, memberships, manualUnmergePairs) }
    }

    fun countIgnoredDuplicateGroups(
        libraryManga: List<LibraryManga>,
        memberships: Map<Long, Long>,
        manualUnmergePairs: Set<String>,
    ): Int {
        if (manualUnmergePairs.isEmpty()) return 0
        return scanCandidates(libraryManga, memberships)
            .count { isGroupFullyIgnored(it.entries, memberships, manualUnmergePairs) }
    }

    private fun scanCandidates(
        libraryManga: List<LibraryManga>,
        memberships: Map<Long, Long>,
    ): List<DuplicateMangaGroup> {
        val grouped = libraryManga
            .distinctBy { it.id }
            .groupBy { normalizeTitle(it.manga.title) }
            .filter { (key, entries) -> key.isNotEmpty() && entries.size > 1 }

        return grouped.mapNotNull { (normalizedTitle, entries) ->
            val sortedEntries = entries.sortedWith(
                compareByDescending<LibraryManga> { it.totalChapters }
                    .thenBy { it.manga.source }
                    .thenBy { it.id },
            )
            val entryGroupIds = sortedEntries.mapNotNull { memberships[it.id] }.toSet()
            val membersWithGroup = sortedEntries.filter { it.id in memberships }.map { it.id }.toSet()
            val allInSameGroup = entryGroupIds.size == 1 && membersWithGroup.size == sortedEntries.size
            if (allInSameGroup) return@mapNotNull null

            DuplicateMangaGroup(
                normalizedTitle = normalizedTitle,
                displayTitle = sortedEntries.first().manga.title,
                entries = sortedEntries.toImmutableList(),
                mergeGroupIds = entryGroupIds,
                groupedMemberIds = membersWithGroup,
            )
        }.sortedBy { it.displayTitle.lowercase() }
    }

    private fun isGroupFullyIgnored(
        entries: List<LibraryManga>,
        memberships: Map<Long, Long>,
        manualUnmergePairs: Set<String>,
    ): Boolean {
        if (manualUnmergePairs.isEmpty()) return false
        val identities = entries.map { IgnoredDuplicatePair.identity(it.manga) }
        for (i in 0 until entries.size) {
            for (j in i + 1 until entries.size) {
                val first = entries[i]
                val second = entries[j]
                val group1 = memberships[first.id]
                val group2 = memberships[second.id]
                val sameGroup = group1 != null && group1 == group2
                if (!sameGroup &&
                    IgnoredDuplicatePair.legacyKey(first.id, second.id) !in manualUnmergePairs &&
                    IgnoredDuplicatePair.key(identities[i], identities[j]) !in manualUnmergePairs
                ) {
                    return false
                }
            }
        }
        return true
    }
}
