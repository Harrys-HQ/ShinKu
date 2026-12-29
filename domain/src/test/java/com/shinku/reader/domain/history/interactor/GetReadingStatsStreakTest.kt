package com.shinku.reader.domain.history.interactor

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Calendar
import java.util.Date

class GetReadingStatsStreakTest {

    private fun dateDaysAgo(base: Date, daysAgo: Int): Date {
        return Calendar.getInstance().apply {
            time = base
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, -daysAgo)
        }.time
    }

    @Test
    fun `parseDateKey parses valid yyyy-MM-dd and rejects invalid strings`() {
        assertNotNull(GetReadingStats.parseDateKey("2026-12-28"))
        assertNull(GetReadingStats.parseDateKey(""))
        assertNull(GetReadingStats.parseDateKey("not-a-date"))
        assertNull(GetReadingStats.parseDateKey("2026-02-30"))
    }

    @Test
    fun `recordCheckIn adds today and prunes entries older than maxDays`() {
        val today = GetReadingStats.parseDateKey("2026-12-29")!!
        val recentKey = GetReadingStats.todayDateKey(dateDaysAgo(today, 10))
        val staleKey = GetReadingStats.todayDateKey(dateDaysAgo(today, 400))

        val updated = GetReadingStats.recordCheckIn(
            existing = setOf(recentKey, staleKey, "invalid"),
            today = today,
            maxDays = 365,
        )

        assertTrue("2026-12-29" in updated)
        assertTrue(recentKey in updated)
        assertTrue(staleKey !in updated)
        assertTrue("invalid" !in updated)
    }

    @Test
    fun `calculateLongestStreak finds longest historical run across disjoint streaks`() {
        val today = GetReadingStats.parseDateKey("2026-12-29")!!
        // Current 2-day run (0, 1) + older 5-day run (10..14)
        val dates = listOf(
            dateDaysAgo(today, 0),
            dateDaysAgo(today, 1),
            dateDaysAgo(today, 10),
            dateDaysAgo(today, 11),
            dateDaysAgo(today, 12),
            dateDaysAgo(today, 13),
            dateDaysAgo(today, 14),
        )

        val longest = GetReadingStats.calculateLongestStreak(dates, currentStreak = 2)
        assertEquals(5, longest)
    }

    @Test
    fun `calculateLongestLocalStreak handles disjoint LocalDate runs`() {
        val today = java.time.LocalDate.of(2026, 12, 29)
        val dates = listOf(
            today,
            today.minusDays(1),
            today.minusDays(6),
            today.minusDays(7),
            today.minusDays(8),
            today.minusDays(9),
        )
        assertEquals(4, GetReadingStats.calculateLongestLocalStreak(dates, currentStreak = 2))
    }
}
