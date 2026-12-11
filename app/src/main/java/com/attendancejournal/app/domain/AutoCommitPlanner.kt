package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import java.time.LocalDate
import java.time.LocalTime

/**
 * Чистая логика планирования автозачёта. Вынесена отдельно, чтобы покрывать
 * unit-тестами идемпотентность и догоняющий зачёт без Android-зависимостей.
 */
object AutoCommitPlanner {

    const val AUTO_COMMIT_HOUR = 23

    /**
     * Даты, которые пора зачесть в статистику: все прошедшие дни плюс сегодняшний
     * после 23:00, кроме уже зачтённых (committed). Возвращает отсортированный ISO-список.
     */
    fun datesToCommit(
        records: List<DailyAttendanceRecord>,
        committed: Collection<String>,
        today: LocalDate,
        now: LocalTime,
        cutoffHour: Int = AUTO_COMMIT_HOUR
    ): List<String> {
        val committedSet = committed.toSet()
        return records.asSequence()
            .map { it.date }
            .filter { it.matches(ISO_DATE) }
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .filter { d ->
                val isPast = d.isBefore(today)
                val isTodayAfterCutoff = d == today && now.hour >= cutoffHour
                (isPast || isTodayAfterCutoff) && !committedSet.contains(d.toString())
            }
            .map { it.toString() }
            .distinct()
            .sorted()
            .toList()
    }

    private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")
}