package com.attendancejournal.app.work

import android.content.Context
import androidx.work.Configuration
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Планировщик ежедневного автозачёта в 23:00 по локальному времени.
 * WorkManager инициализируется вручную: автоинициализация через
 * androidx.startup отключена в манифесте, потому что R8 в release-сборке
 * ломает рефлексию InitializationProvider. Ручной initialize обходит эту проблему.
 */
object AutoCommitScheduler {

    private const val WORK_NAME = "daily_auto_commit"
    private const val HOUR = 23

    @Volatile
    private var initialized = false

    @Synchronized
    private fun workManager(context: Context): WorkManager {
        val app = context.applicationContext
        if (!initialized) {
            runCatching {
                WorkManager.initialize(app, Configuration.Builder().build())
            }
            initialized = true
        }
        return WorkManager.getInstance(app)
    }

    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(LocalTime.of(HOUR, 0))
        if (!now.isBefore(next)) next = next.plusDays(1)
        val delayMs = Duration.between(now, next).toMillis().coerceAtLeast(0L)
        val request = OneTimeWorkRequestBuilder<DailyAutoCommitWorker>()
            .setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
            .addTag(WORK_NAME)
            .build()
        workManager(context).enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    fun cancel(context: Context) {
        runCatching { workManager(context).cancelUniqueWork(WORK_NAME) }
    }
}