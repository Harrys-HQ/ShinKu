package com.shinku.reader.domain.history.model

enum class StreakStatus {
    INACTIVE,
    SAFE_TODAY,
    AT_RISK,
    SHIELD_ACTIVE,
}

data class DailyQuest(
    val id: String,
    val title: String,
    val description: String,
    val current: Int,
    val target: Int,
    val xpReward: Int,
    val grantsShield: Boolean = false,
    val isCompleted: Boolean = current >= target,
) {
    val progress: Float
        get() = if (target > 0) (current.toFloat() / target.toFloat()).coerceIn(0f, 1f) else 0f
}

data class XpBreakdown(
    val chaptersXp: Long = 0L,
    val hoursXp: Long = 0L,
    val streakXp: Long = 0L,
    val completedXp: Long = 0L,
    val badgeXp: Long = 0L,
    val checkInXp: Long = 0L,
    val dailyQuestXp: Long = 0L,
)

data class SanctuaryLevelInfo(
    val totalXp: Long,
    val level: Int,
    val currentLevelXp: Long,
    val nextLevelXp: Long,
    val levelProgress: Float,
    val defaultRankTitle: String,
    val streakShields: Int,
    val shieldProtectedDays: Int,
    val dailyQuests: List<DailyQuest>,
    val streakStatus: StreakStatus = StreakStatus.INACTIVE,
    val dailyCheckInDone: Boolean = false,
    val xpBreakdown: XpBreakdown = XpBreakdown(),
    val bonusShields: Int = 0,
)

object SanctuaryXpEngine {

    private val RANK_TIERS = listOf(
        1 to "Sanctuary Initiate",
        2 to "Apprentice",
        3 to "Page Turner",
        7 to "Avid Reader",
        12 to "Manga Scholar",
        18 to "Grand Chronicler",
        25 to "Sanctuary Master",
        35 to "Sanctuary Grandmaster",
        50 to "Mythic Sovereign",
    )

    fun calculateAvailableShields(
        currentStreak: Int,
        questShields: Int,
        bonusShields: Int = 0,
        shieldProtectedDays: Int = 0,
    ): Int = (1 + (currentStreak / 7) + questShields + bonusShields - shieldProtectedDays).coerceIn(0, 5)

    fun nextRankMilestone(level: Int): Pair<Int, String>? =
        RANK_TIERS.firstOrNull { (threshold, _) -> threshold > level }

    fun calculate(
        chaptersRead: Int,
        totalDurationMs: Long,
        currentStreak: Int,
        completedMangaCount: Int,
        earnedBadges: List<Badge> = emptyList(),
        dailyChaptersToday: Int = 0,
        dailyMinutesToday: Int = 0,
        shieldProtectedDays: Int = 0,
        dailyCheckInDone: Boolean = false,
        streakStatus: StreakStatus = StreakStatus.INACTIVE,
        longestStreak: Int = currentStreak,
        totalCheckInDays: Int = if (dailyCheckInDone) 1 else 0,
        bonusShields: Int = 0,
    ): SanctuaryLevelInfo {
        val hoursRead = totalDurationMs / (1000L * 60L * 60L)
        val badgeXp = earnedBadges.sumOf { badge ->
            when (badge.tier) {
                BadgeTier.BRONZE -> 50L
                BadgeTier.SILVER -> 100L
                BadgeTier.GOLD -> 200L
                BadgeTier.PLATINUM -> 350L
                BadgeTier.MYTHIC -> 500L
            }
        }

        val dailyQuests = listOf(
            DailyQuest(
                id = "daily_immerse",
                title = "Daily Immersion",
                description = "Read at least 1 chapter today",
                current = dailyChaptersToday.coerceAtMost(1),
                target = 1,
                xpReward = 50,
                grantsShield = false,
            ),
            DailyQuest(
                id = "daily_focus",
                title = "Deep Sanctuary Focus",
                description = "Spend 15 minutes reading today",
                current = dailyMinutesToday.coerceAtMost(15),
                target = 15,
                xpReward = 100,
                grantsShield = true,
            ),
            DailyQuest(
                id = "daily_checkin",
                title = "Sanctuary Check-In",
                description = "Check in to your library today",
                current = if (dailyCheckInDone) 1 else 0,
                target = 1,
                xpReward = 50,
                grantsShield = true,
            ),
        )

        val chaptersXp = chaptersRead.toLong() * 25L
        val hoursXp = hoursRead * 40L
        val streakXp = maxOf(currentStreak, longestStreak).toLong() * 60L
        val completedXp = completedMangaCount.toLong() * 120L
        val checkInXp = maxOf(totalCheckInDays, if (dailyCheckInDone) 1 else 0).toLong() * 50L
        val dailyQuestXp = dailyQuests
            .filter { it.isCompleted && it.id != "daily_checkin" }
            .sumOf { it.xpReward.toLong() }

        val breakdown = XpBreakdown(
            chaptersXp = chaptersXp,
            hoursXp = hoursXp,
            streakXp = streakXp,
            completedXp = completedXp,
            badgeXp = badgeXp,
            checkInXp = checkInXp,
            dailyQuestXp = dailyQuestXp,
        )

        val totalXp = chaptersXp + hoursXp + streakXp + completedXp + badgeXp + checkInXp + dailyQuestXp

        // Progressive RPG Level Curve: Level N requires 300 + (N - 1) * 150 XP for the next level
        var level = 1
        var remainingXp = totalXp
        var xpForNext = 300L
        while (remainingXp >= xpForNext) {
            remainingXp -= xpForNext
            level++
            xpForNext = 300L + (level - 1) * 150L
        }

        val progress = if (xpForNext > 0L) {
            (remainingXp.toFloat() / xpForNext.toFloat()).coerceIn(0f, 1f)
        } else {
            0f
        }

        val rankTitle = RANK_TIERS.lastOrNull { (threshold, _) -> level >= threshold }?.second
            ?: "Sanctuary Initiate"

        val questShields = dailyQuests.count { it.isCompleted && it.grantsShield }
        val availableShields = calculateAvailableShields(
            currentStreak = currentStreak,
            questShields = questShields,
            bonusShields = bonusShields,
            shieldProtectedDays = shieldProtectedDays,
        )

        return SanctuaryLevelInfo(
            totalXp = totalXp,
            level = level,
            currentLevelXp = remainingXp,
            nextLevelXp = xpForNext,
            levelProgress = progress,
            defaultRankTitle = rankTitle,
            streakShields = availableShields,
            shieldProtectedDays = shieldProtectedDays,
            dailyQuests = dailyQuests,
            streakStatus = streakStatus,
            dailyCheckInDone = dailyCheckInDone,
            xpBreakdown = breakdown,
            bonusShields = bonusShields,
        )
    }
}
