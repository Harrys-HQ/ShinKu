package com.shinku.reader.presentation.more.stats.data

sealed interface StatsData {

    data class Overview(
        val libraryMangaCount: Int,
        val completedMangaCount: Int,
        val totalReadDuration: Long,
    ) : StatsData

    data class Titles(
        val globalUpdateItemCount: Int,
        val startedMangaCount: Int,
        val localMangaCount: Int,
    ) : StatsData

    data class Chapters(
        val totalChapterCount: Int,
        val readChapterCount: Int,
        val downloadCount: Int,
    ) : StatsData

    data class Trackers(
        val trackedTitleCount: Int,
        val meanScore: Double,
        val trackerCount: Int,
        val ratingDistribution: com.shinku.reader.domain.track.model.RatingDistribution? = null,
    ) : StatsData

    // SY -->
    data class Streaks(
        val currentStreak: Int,
        val longestStreak: Int = currentStreak,
    ) : StatsData

    data class Genres(
        val topGenres: List<String>,
    ) : StatsData

    data class Authors(
        val topAuthors: List<String>,
    ) : StatsData

    data class TimeStats(
        val timeOfDayHistory: Map<Int, Long>,
        val dailyHistory: Map<java.util.Date, Long> = emptyMap(),
    ) : StatsData

    data class VelocityStats(
        val averageVelocity: Double,
        val dailyVelocity: Map<java.util.Date, Double>,
    ) : StatsData

    data class Milestones(
        val badges: List<com.shinku.reader.domain.history.model.Badge>,
        val earnedBadges: List<com.shinku.reader.domain.history.model.Badge> = badges.filter { it.isEarned },
        val levelInfo: com.shinku.reader.domain.history.model.SanctuaryLevelInfo? = null,
    ) : StatsData
    // SY <--
}
