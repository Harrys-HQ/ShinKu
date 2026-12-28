package com.shinku.reader.data.notification

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkerParameters
import com.shinku.reader.R
import com.shinku.reader.domain.history.interactor.GetReadingStats
import com.shinku.reader.domain.history.model.StreakStatus
import com.shinku.reader.exh.source.ShinKuPreferences
import com.shinku.reader.ui.main.MainActivity
import com.shinku.reader.util.system.workManager
import kotlinx.coroutines.CancellationException
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.util.Calendar
import java.util.TimeZone
import java.util.concurrent.TimeUnit

class StreakReminderJob(
    private val context: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(context, workerParams) {

    private val getReadingStats: GetReadingStats = Injekt.get()
    private val shinkuPreferences: ShinKuPreferences = Injekt.get()

    override suspend fun doWork(): Result {
        if (!shinkuPreferences.streakReminderEnabled().get()) {
            return Result.success()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return Result.success()
        }

        val notificationManager = NotificationManagerCompat.from(context)
        if (!notificationManager.areNotificationsEnabled()) {
            return Result.success()
        }

        return try {
            val todayKey = GetReadingStats.todayDateKey()
            val lastReminderDate = shinkuPreferences.lastStreakReminderDate().get()
            val stats = getReadingStats.await(
                dailyCheckInDate = shinkuPreferences.lastDailyCheckInDate().get(),
                dailyCheckInDates = shinkuPreferences.dailyCheckInDates().get(),
            )

            if (!shouldNotifyForStreak(stats.currentStreak, stats.levelInfo.streakStatus, lastReminderDate, todayKey)) {
                return Result.success()
            }

            val title = if (stats.levelInfo.streakStatus == StreakStatus.SHIELD_ACTIVE) {
                "Last chance to save your ${stats.currentStreak}-day streak"
            } else {
                "Keep your ${stats.currentStreak}-day reading streak alive"
            }
            val body = when {
                stats.levelInfo.streakStatus == StreakStatus.SHIELD_ACTIVE ->
                    "A streak shield is bridging yesterday. Read a chapter or check in before midnight."
                stats.levelInfo.streakShields == 0 ->
                    "Read a chapter or check in before midnight so you don't lose your streak."
                else -> {
                    val shieldWord = if (stats.levelInfo.streakShields == 1) "shield" else "shields"
                    "Read a chapter or check in before midnight (${stats.levelInfo.streakShields} $shieldWord ready)."
                }
            }

            val launchIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                Notifications.ID_STREAK_REMINDER,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_STREAK_REMINDER)
                .setSmallIcon(R.drawable.ic_tachi)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            notificationManager.notify(Notifications.ID_STREAK_REMINDER, notification)
            shinkuPreferences.lastStreakReminderDate().set(todayKey)
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success()
        }
    }

    companion object {
        const val TAG = "SanctuaryStreakReminder"
        private const val DEFAULT_REMINDER_HOUR = 20

        internal fun calculateInitialDelayMillis(
            nowMillis: Long,
            targetHour: Int = DEFAULT_REMINDER_HOUR,
            timeZone: TimeZone = TimeZone.getDefault(),
        ): Long {
            val target = Calendar.getInstance(timeZone).apply {
                timeInMillis = nowMillis
                set(Calendar.HOUR_OF_DAY, targetHour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMillis) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            return (target.timeInMillis - nowMillis).coerceAtLeast(0L)
        }

        internal fun shouldNotifyForStreak(
            currentStreak: Int,
            streakStatus: StreakStatus,
            lastReminderDate: String,
            todayKey: String,
        ): Boolean {
            if (currentStreak <= 0) return false
            if (lastReminderDate == todayKey) return false
            return streakStatus == StreakStatus.AT_RISK || streakStatus == StreakStatus.SHIELD_ACTIVE
        }

        fun setupTask(
            context: Context,
            enabled: Boolean? = null,
            forceUpdate: Boolean = false,
        ) {
            val isEnabled = enabled ?: Injekt.get<ShinKuPreferences>().streakReminderEnabled().get()
            if (!isEnabled) {
                context.workManager.cancelUniqueWork(TAG)
                NotificationManagerCompat.from(context).cancel(Notifications.ID_STREAK_REMINDER)
                return
            }

            val delayMillis = calculateInitialDelayMillis(System.currentTimeMillis())
            val request = PeriodicWorkRequestBuilder<StreakReminderJob>(1, TimeUnit.DAYS)
                .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
                .addTag(TAG)
                .build()

            val policy = if (forceUpdate) {
                ExistingPeriodicWorkPolicy.UPDATE
            } else {
                ExistingPeriodicWorkPolicy.KEEP
            }
            context.workManager.enqueueUniquePeriodicWork(TAG, policy, request)
        }
    }
}
