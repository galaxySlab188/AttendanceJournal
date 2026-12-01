package com.attendancejournal.app.data.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek

@Serializable
data class JournalConfig(
    val groupName: String = "",
    val referenceMonday: String = "2026-09-07",
    val cycleLength: Int = 2,
    val referenceWeekNumber: Int = 1,
    val presentSymbol: String = "+",
    val absentSymbol: String = "-",
    val reasons: List<String> = listOf("НЕУВ", "УВ", "ОСВ"),
    val holidays: List<String> = emptyList(),
    val validUntil: String? = null,
    val subgroups: List<SubgroupConfig> = emptyList(),
    val schedule: List<WeekSchedule> = emptyList(),
    val exportFormat: ExportFormatConfig = ExportFormatConfig()
) {
    fun normalized(): JournalConfig {
        val safeCycle = cycleLength.coerceIn(1, 12)
        val safeRefWeek = referenceWeekNumber.coerceIn(1, safeCycle)
        val safePresent = presentSymbol.ifBlank { "+" }
        val safeAbsent = absentSymbol.ifBlank { "-" }
        val existingByWeek = schedule.associateBy { it.weekNumber }
        val normalizedSchedule = (1..safeCycle).map { weekNum ->
            val existingDays = existingByWeek[weekNum]?.days.orEmpty()
            val normalizedDays = WORK_DAYS.associate { day ->
                day.name to (existingDays[day.name].orEmpty())
            }
            WeekSchedule(weekNumber = weekNum, days = normalizedDays)
        }
        return copy(
            cycleLength = safeCycle,
            referenceWeekNumber = safeRefWeek,
            presentSymbol = safePresent,
            absentSymbol = safeAbsent,
            reasons = reasons.map { it.trim() }.filter { it.isNotEmpty() },
            holidays = holidays.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            validUntil = validUntil?.trim()?.takeIf { it.isNotEmpty() },
            schedule = normalizedSchedule
        )
    }

    companion object {
        val WORK_DAYS: List<DayOfWeek> = listOf(
            DayOfWeek.MONDAY,
            DayOfWeek.TUESDAY,
            DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY,
            DayOfWeek.FRIDAY,
            DayOfWeek.SATURDAY
        )
    }
}

@Serializable
data class SubgroupConfig(
    val name: String = "",
    val students: List<String> = emptyList()
)

@Serializable
data class WeekSchedule(
    val weekNumber: Int = 1,
    val days: Map<String, List<String>> = emptyMap()
)

@Serializable
data class ExportFormatConfig(
    val includeDayOfWeek: Boolean = true,
    val includeDate: Boolean = true,
    val includeWeekNumber: Boolean = true,
    val includeClassesList: Boolean = true,
    val includeSubgroupHeaders: Boolean = true,
    val studentLineTemplate: String = "{num} {name} {marks}({reason})",
    val includeFooterStats: Boolean = true
)

@Serializable
data class StudentDayMark(
    val marks: List<Boolean> = emptyList(),
    val reason: String? = null
)

@Serializable
data class DailyAttendanceRecord(
    val date: String,
    val weekOverride: Int? = null,
    val classCountOverride: Int? = null,
    val customClasses: List<String>? = null,
    val studentMarks: Map<String, StudentDayMark> = emptyMap()
)

enum class ExportMode {
    FULL,
    ABSENT_ONLY
}

fun DayOfWeek.toRussianName(): String = when (this) {
    DayOfWeek.MONDAY -> "Понедельник"
    DayOfWeek.TUESDAY -> "Вторник"
    DayOfWeek.WEDNESDAY -> "Среда"
    DayOfWeek.THURSDAY -> "Четверг"
    DayOfWeek.FRIDAY -> "Пятница"
    DayOfWeek.SATURDAY -> "Суббота"
    DayOfWeek.SUNDAY -> "Воскресенье"
}

fun DayOfWeek.toRussianShortName(): String = when (this) {
    DayOfWeek.MONDAY -> "Пн"
    DayOfWeek.TUESDAY -> "Вт"
    DayOfWeek.WEDNESDAY -> "Ср"
    DayOfWeek.THURSDAY -> "Чт"
    DayOfWeek.FRIDAY -> "Пт"
    DayOfWeek.SATURDAY -> "Сб"
    DayOfWeek.SUNDAY -> "Вс"
}
