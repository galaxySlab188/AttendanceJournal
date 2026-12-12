package com.attendancejournal.app.domain.excel

import com.attendancejournal.app.data.model.JournalStats
import java.util.Random
import kotlin.math.roundToInt

/**
 * Детерминированный генератор пресетов 30x30 и 100x90 (единый фиксированный seed с Контуром C).
 */
object BenchmarkDatasetFactory {

    private const val FIXED_SEED = 42026L

    private val SURNAMES = listOf(
        "Абрамов", "Белова", "Воронов", "Громова", "Давыдов", "Ершова", "Жуков", "Зайцева",
        "Иванов", "Киселёва", "Лебедев", "Морозова", "Новиков", "Орлова", "Павлов", "Романова",
        "Соколов", "Тихонова", "Ушаков", "Фёдорова", "Харитонов", "Цветкова", "Чернов", "Ширяева",
        "Щербаков", "Юдина", "Яковлев", "Баранов", "Власова", "Гусев"
    )
    private val INITIALS = listOf("А.", "К.", "Д.", "Е.", "М.", "С.", "И.", "Н.", "Т.", "О.")

    fun generatePreset(studentCount: Int, sessionCount: Int): ExcelReportDataset {
        val rng = Random(FIXED_SEED + studentCount * 1000L + sessionCount)
        val headers = (1..sessionCount).map { "З-$it" }
        val statsMap = mutableMapOf<String, List<Int>>()
        val studentNames = mutableListOf<String>()

        val rows = (0 until studentCount).map { idx ->
            val name = when (idx) {
                0 -> "Иванов А. \"Тест\" & <XML>"
                1 -> "=SUM(A1)"
                2 -> "+cmd|'/C calc'!A0"
                3 -> "@test_user"
                else -> "${SURNAMES[idx % SURNAMES.size]} ${INITIALS[(idx / SURNAMES.size) % INITIALS.size]}"
            }
            studentNames += name

            var present = 0
            var excused = 0
            var unexcused = 0
            val statuses = ArrayList<String>(sessionCount)

            for (col in 0 until sessionCount) {
                val roll = rng.nextInt(100)
                when {
                    roll < 82 -> {
                        present += 1
                        statuses.add("+")
                    }
                    roll < 91 -> {
                        excused += 1
                        statuses.add("- (УВ)")
                    }
                    else -> {
                        unexcused += 1
                        statuses.add("-")
                    }
                }
            }

            statsMap[idx.toString()] = listOf(present, excused, unexcused)
            val totalAbs = excused + unexcused
            val pct = if (sessionCount > 0) {
                ((present.toDouble() / sessionCount.toDouble()) * 1000.0).roundToInt() / 10.0
            } else {
                100.0
            }

            ExcelStudentRow(
                number = idx + 1,
                studentName = name,
                sessionStatuses = statuses,
                statusSummary = statuses.joinToString(""),
                totalAbsences = totalAbs,
                excusedAbsences = excused,
                unexcusedAbsences = unexcused,
                lateCount = 0,
                attendancePercent = pct
            )
        }

        return ExcelReportDataset(
            groupName = "БГУ-Бенчмарк-${studentCount}x$sessionCount",
            reportPeriod = "Пресет ${studentCount}x$sessionCount (seed=$FIXED_SEED)",
            generatedDate = "2026-12-05",
            sessionColumnHeaders = headers,
            rows = rows,
            cumulativeStats = JournalStats(v = 1, n = sessionCount, last = "2026-12-05", s = statsMap),
            cumulativeStudentNames = studentNames
        )
    }
}
