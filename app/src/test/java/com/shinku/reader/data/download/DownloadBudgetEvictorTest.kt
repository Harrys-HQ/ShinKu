package com.shinku.reader.data.download

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DownloadBudgetEvictorTest {

    @Test
    fun `planEviction protects unread and bookmarked chapters and evicts oldest read first`() {
        val unread = DownloadedChapterCandidate(1L, 10L, "Ch 1", 500L, isRead = false, isBookmarked = false, lastReadAtMs = 1L)
        val bookmarked = DownloadedChapterCandidate(1L, 11L, "Ch 2", 500L, isRead = true, isBookmarked = true, lastReadAtMs = 2L)
        val readOld = DownloadedChapterCandidate(1L, 12L, "Ch 3", 400L, isRead = true, isBookmarked = false, lastReadAtMs = 100L)
        val readNew = DownloadedChapterCandidate(1L, 13L, "Ch 4", 400L, isRead = true, isBookmarked = false, lastReadAtMs = 500L)

        // Total = 1800, budget = 1400 -> evict 400 bytes (readOld only)
        val plan = DownloadBudgetEvictor.planEviction(
            candidates = listOf(unread, bookmarked, readNew, readOld),
            budgetBytes = 1400L,
        )
        assertEquals(1800L, plan.totalBytesBefore)
        assertEquals(2, plan.protectedCount)
        assertEquals(listOf(12L), plan.toEvict.map { it.chapterId })
        assertEquals(400L, plan.bytesReclaimed)
    }

    @Test
    fun `planEviction returns empty when within budget or budget is zero`() {
        val read = DownloadedChapterCandidate(1L, 12L, "Ch 3", 400L, isRead = true, isBookmarked = false, lastReadAtMs = 100L)
        assertTrue(DownloadBudgetEvictor.planEviction(listOf(read), budgetBytes = 500L).toEvict.isEmpty())
        assertTrue(DownloadBudgetEvictor.planEviction(listOf(read), budgetBytes = 0L).toEvict.isEmpty())
    }
}
