package com.attendancejournal.app.work

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import com.attendancejournal.app.data.storage.JournalRepository

/**
 * Фоновый воркер автозачёта. Проверяет наличие журнала за текущую дату,
 * идемпотентно фиксирует день в статистику (реестр committed) и перепланирует
 * следующий запуск на 23:00. Догоняющий зачёт выполняется тем же путём.
 */
class DailyAutoCommitWorker(
    appContext: Context,
    params: WorkerParameters
) : Worker(appContext, params) {

    override fun doWork(): Result {
        return try {
            val repository = JournalRepository(applicationContext)
            if (!repository.isAutoCommitEnabled()) {
                return Result.success()
            }
            repository.runAutoCommitCatchUp()
            AutoCommitScheduler.schedule(applicationContext)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}