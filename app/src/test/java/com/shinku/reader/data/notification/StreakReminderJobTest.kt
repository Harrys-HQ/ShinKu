package com.shinku.reader.data.notification

import com.shinku.reader.domain.history.model.StreakStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.util.Calendar
import java.util.TimeZone

class StreakReminderJobTest {

    @Test
    fun `calculateInitialDelayMillis targets same day before 20_00 and next day at or after 20_00`() {
        val tz = TimeZone.getTimeZone("UTC")
        fun utcMillis(day: Int, hour: Int, minute: Int = 0): Long {
            return Calendar.getInstance(tz).apply {
                set(2026, Calendar.DECEMBER, day, hour, minute, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis
        }

        // 18:30 -> 1h 30m later same day
        val before = utcMillis(day = 28, hour = 18, minute = 30)
        assertEquals(90 * 60 * 1000L, StreakReminderJob.calculateInitialDelayMillis(before, 20, tz))

        // Exactly 20:00 -> 24h later next day
        val exact = utcMillis(day = 28, hour = 20, minute = 0)
        assertEquals(24 * 60 * 60 * 1000L, StreakReminderJob.calculateInitialDelayMillis(exact, 20, tz))

        // 21:15 -> 22h 45m later next day
        val after = utcMillis(day = 28, hour = 21, minute = 15)
        assertEquals((22 * 60 + 45) * 60 * 1000L, StreakReminderJob.calculateInitialDelayMillis(after, 20, tz))
    }

    @Test
    fun `shouldNotifyForStreak fires only when streak is active and at risk and not yet notified today`() {
        val today = "2026-12-28"
        assertTrue(StreakReminderJob.shouldNotifyForStreak(5, StreakStatus.AT_RISK, "", today))
        assertTrue(StreakReminderJob.shouldNotifyForStreak(5, StreakStatus.SHIELD_ACTIVE, "2026-12-27", today))

        // Suppressed cases
        assertFalse(StreakReminderJob.shouldNotifyForStreak(0, StreakStatus.AT_RISK, "", today))
        assertFalse(StreakReminderJob.shouldNotifyForStreak(5, StreakStatus.SAFE_TODAY, "", today))
        assertFalse(StreakReminderJob.shouldNotifyForStreak(5, StreakStatus.INACTIVE, "", today))
        assertFalse(StreakReminderJob.shouldNotifyForStreak(5, StreakStatus.AT_RISK, today, today))
    }
}
