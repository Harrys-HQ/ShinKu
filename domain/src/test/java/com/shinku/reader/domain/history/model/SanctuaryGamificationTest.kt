package com.shinku.reader.domain.history.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SanctuaryGamificationTest {

    @Test
    fun `completing 15 minutes reading awards +1 shield without completing chapters`() {
        val info = SanctuaryXpEngine.calculate(
            chaptersRead = 10,
            totalDurationMs = 1000L * 60L * 60L,
            currentStreak = 3,
            completedMangaCount = 0,
            dailyChaptersToday = 0,
            dailyMinutesToday = 15,
            dailyCheckInDone = false,
            streakStatus = StreakStatus.AT_RISK,
        )

        val focusQuest = info.dailyQuests.first { it.id == "daily_focus" }
        assertTrue(focusQuest.isCompleted)
        assertTrue(focusQuest.grantsShield)
        assertEquals(2, info.streakShields)
        assertEquals(StreakStatus.AT_RISK, info.streakStatus)
    }

    @Test
    fun `completing daily check-in awards +1 shield without completing chapters`() {
        val info = SanctuaryXpEngine.calculate(
            chaptersRead = 10,
            totalDurationMs = 1000L * 60L * 60L,
            currentStreak = 3,
            completedMangaCount = 0,
            dailyChaptersToday = 0,
            dailyMinutesToday = 0,
            dailyCheckInDone = true,
            streakStatus = StreakStatus.SAFE_TODAY,
        )

        val checkInQuest = info.dailyQuests.first { it.id == "daily_checkin" }
        assertTrue(checkInQuest.isCompleted)
        assertTrue(checkInQuest.grantsShield)
        assertTrue(info.dailyCheckInDone)
        assertEquals(2, info.streakShields)
        assertEquals(StreakStatus.SAFE_TODAY, info.streakStatus)
    }

    @Test
    fun `completing both non-chapter quests awards +2 shields, capped at 5 and reduced by protected days`() {
        val bothDone = SanctuaryXpEngine.calculate(
            chaptersRead = 10,
            totalDurationMs = 1000L * 60L * 60L,
            currentStreak = 3,
            completedMangaCount = 0,
            dailyChaptersToday = 0,
            dailyMinutesToday = 20,
            dailyCheckInDone = true,
            shieldProtectedDays = 0,
        )
        assertEquals(3, bothDone.streakShields)

        val chapterOnly = SanctuaryXpEngine.calculate(
            chaptersRead = 10,
            totalDurationMs = 1000L * 60L * 60L,
            currentStreak = 3,
            completedMangaCount = 0,
            dailyChaptersToday = 1,
            dailyMinutesToday = 0,
            dailyCheckInDone = false,
        )
        val immerseQuest = chapterOnly.dailyQuests.first { it.id == "daily_immerse" }
        assertTrue(immerseQuest.isCompleted)
        assertFalse(immerseQuest.grantsShield)
        assertEquals(1, chapterOnly.streakShields)

        val capped = SanctuaryXpEngine.calculate(
            chaptersRead = 10,
            totalDurationMs = 1000L * 60L * 60L,
            currentStreak = 35,
            completedMangaCount = 0,
            dailyMinutesToday = 20,
            dailyCheckInDone = true,
            shieldProtectedDays = 1,
        )
        // 1 base + (35/7 = 5) + 2 quests - 1 protected = 7, capped at 5
        assertEquals(5, capped.streakShields)
    }

    @Test
    fun `XP never drops when currentStreak resets below longestStreak and breakdown sums to totalXp`() {
        val beforeBreak = SanctuaryXpEngine.calculate(
            chaptersRead = 20,
            totalDurationMs = 2L * 60L * 60L * 1000L,
            currentStreak = 14,
            longestStreak = 14,
            completedMangaCount = 1,
            totalCheckInDays = 5,
            dailyCheckInDone = true,
        )
        val afterBreak = SanctuaryXpEngine.calculate(
            chaptersRead = 20,
            totalDurationMs = 2L * 60L * 60L * 1000L,
            currentStreak = 1,
            longestStreak = 14,
            completedMangaCount = 1,
            totalCheckInDays = 5,
            dailyCheckInDone = false,
        )

        assertEquals(beforeBreak.totalXp, afterBreak.totalXp)
        assertEquals(beforeBreak.level, afterBreak.level)

        val b = afterBreak.xpBreakdown
        assertEquals(
            b.chaptersXp + b.hoursXp + b.streakXp + b.completedXp + b.badgeXp + b.checkInXp + b.dailyQuestXp,
            afterBreak.totalXp,
        )
        assertEquals(2 to "Apprentice", SanctuaryXpEngine.nextRankMilestone(1))
        assertEquals(null, SanctuaryXpEngine.nextRankMilestone(50))
    }
}
