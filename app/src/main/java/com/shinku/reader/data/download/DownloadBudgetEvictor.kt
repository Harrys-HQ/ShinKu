package com.shinku.reader.data.download

data class DownloadedChapterCandidate(
    val mangaId: Long,
    val chapterId: Long,
    val chapterName: String,
    val sizeBytes: Long,
    val isRead: Boolean,
    val isBookmarked: Boolean,
    val lastReadAtMs: Long,
)

data class EvictionPlan(
    val totalBytesBefore: Long,
    val budgetBytes: Long,
    val toEvict: List<DownloadedChapterCandidate>,
    val bytesReclaimed: Long,
    val protectedCount: Int,
)

object DownloadBudgetEvictor {

    fun planEviction(
        candidates: List<DownloadedChapterCandidate>,
        budgetBytes: Long,
    ): EvictionPlan {
        val totalBytes = candidates.sumOf { it.sizeBytes.coerceAtLeast(0L) }
        val protectedCount = candidates.count { !it.isRead || it.isBookmarked }
        if (budgetBytes <= 0L || totalBytes <= budgetBytes) {
            return EvictionPlan(
                totalBytesBefore = totalBytes,
                budgetBytes = budgetBytes,
                toEvict = emptyList(),
                bytesReclaimed = 0L,
                protectedCount = protectedCount,
            )
        }

        val eligible = candidates
            .filter { it.isRead && !it.isBookmarked }
            .sortedBy { it.lastReadAtMs }

        val toEvict = mutableListOf<DownloadedChapterCandidate>()
        var reclaimed = 0L
        for (candidate in eligible) {
            if (totalBytes - reclaimed <= budgetBytes) break
            toEvict.add(candidate)
            reclaimed += candidate.sizeBytes.coerceAtLeast(0L)
        }

        return EvictionPlan(
            totalBytesBefore = totalBytes,
            budgetBytes = budgetBytes,
            toEvict = toEvict,
            bytesReclaimed = reclaimed,
            protectedCount = protectedCount,
        )
    }
}
