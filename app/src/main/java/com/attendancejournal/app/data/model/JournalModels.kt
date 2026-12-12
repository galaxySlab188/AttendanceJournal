package com.attendancejournal.app.data.model

import kotlinx.serialization.Serializable
import java.time.DayOfWeek

/**
 * Принадлежность студента к подгруппе.
 * NONE — общий поток (не распределён). Значение по умолчанию обеспечивает
 * совместимость с файлами конфигурации версии 1.1.0, где деления не было.
 */
@Serializable
enum class Subgroup { NONE, GROUP_A, GROUP_B }

/**
 * Режим подгрупп для отдельной пары в расписании и для фильтра на экране журнала.
 * ALL — общий поток (обе подгруппы), значение по умолчанию.
 */
@Serializable
enum class SubgroupMode { ALL, GROUP_A, GROUP_B }

@Serializable
data class JournalStats(
    val v: Int = 1,
    val n: Int = 0,
    val last: String = "",
    val s: Map<String, List<Int>> = emptyMap(),
    /**
     * Даты (YYYY-MM-DD), уже зачтённые в статистику. Гарантирует идемпотентность
     * автозачёта: повторный запуск за ту же дату не дублирует часы и пропуски.
     * Пустой список по умолчанию сохраняет совместимость с версиями 1.0–1.1.1.
     */
    val committed: List<String> = emptyList()
) {
    fun normalized(studentCount: Int? = null): JournalStats {
        val safeVersion = if (v <= 0) 1 else v
        val safeN = n.coerceAtLeast(0)
        val cleanS = buildMap<String, List<Int>> {
            s.forEach { (key, triple) ->
                val idx = key.trim().toIntOrNull()
                if (idx != null && idx >= 0 && (studentCount == null || idx < studentCount)) {
                    val p = triple.getOrNull(0)?.coerceAtLeast(0) ?: 0
                    val e = triple.getOrNull(1)?.coerceAtLeast(0) ?: 0
                    val u = triple.getOrNull(2)?.coerceAtLeast(0) ?: 0
                    val l = triple.getOrNull(3)?.coerceAtLeast(0) ?: 0
                    put(idx.toString(), listOf(p, e, u, l))
                }
            }
            if (studentCount != null && studentCount > 0) {
                for (idx in 0 until studentCount) {
                    val k = idx.toString()
                    if (!containsKey(k)) {
                        put(k, listOf(0, 0, 0, 0))
                    }
                }
            }
        }
        return JournalStats(
            v = safeVersion,
            n = safeN,
            last = last.trim(),
            s = cleanS,
            committed = committed.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        )
    }
}

@Serializable
data class JournalConfig(
    val groupName: String = "",
    val referenceMonday: String = "2026-09-07",
    val cycleLength: Int = 2,
    val referenceWeekNumber: Int = 1,
    val presentSymbol: String = "+",
    val absentSymbol: String = "-",
    /** Символ опоздания (ОП) в текстовых отчётах и ячейках .xlsx. */
    val lateSymbol: String = "ОП",
    val reasons: List<String> = listOf("НЕУВ", "УВ", "ОСВ"),
    val holidays: List<String> = emptyList(),
    val validUntil: String? = null,
    val subgroups: List<SubgroupConfig> = emptyList(),
    val schedule: List<WeekSchedule> = emptyList(),
    val exportFormat: ExportFormatConfig = ExportFormatConfig(),
    /**
     * Принадлежность студента к подгруппе: ключ — «индексПодгруппы:ФИО».
     * Пустая карта (значение по умолчанию) означает общий поток и сохраняет
     * полную обратную совместимость с конфигурациями версии 1.1.0.
     */
    val studentSubgroups: Map<String, Subgroup> = emptyMap(),
    val stats: JournalStats? = null
) {
    fun normalized(): JournalConfig {
        val safeCycle = cycleLength.coerceIn(1, 12)
        val safeRefWeek = referenceWeekNumber.coerceIn(1, safeCycle)
        val safePresent = presentSymbol.ifBlank { "+" }
        val safeAbsent = absentSymbol.ifBlank { "-" }
        val safeLate = lateSymbol.ifBlank { "ОП" }
        val existingByWeek = schedule.associateBy { it.weekNumber }
        val normalizedSchedule = (1..safeCycle).map { weekNum ->
            val existingDays = existingByWeek[weekNum]?.days.orEmpty()
            val existingModes = existingByWeek[weekNum]?.classModes.orEmpty()
            val normalizedDays = WORK_DAYS.associate { day ->
                day.name to (existingDays[day.name].orEmpty())
            }
            val normalizedModes = WORK_DAYS.associate { day ->
                val classCount = normalizedDays[day.name].orEmpty().size
                val aligned = List(classCount) { i -> existingModes[day.name]?.getOrNull(i) ?: SubgroupMode.ALL }
                day.name to aligned
            }.filterValues { modes -> modes.any { it != SubgroupMode.ALL } }
            WeekSchedule(weekNumber = weekNum, days = normalizedDays, classModes = normalizedModes)
        }
        val totalStudents = subgroups.sumOf { it.students.size }
        val normalizedSubgroups = studentSubgroups
            .filterKeys { it.isNotBlank() }
            .mapKeys { (k, _) -> k.trim() }
        return copy(
            cycleLength = safeCycle,
            referenceWeekNumber = safeRefWeek,
            presentSymbol = safePresent,
            absentSymbol = safeAbsent,
            lateSymbol = safeLate,
            reasons = reasons.map { it.trim() }.filter { it.isNotEmpty() },
            holidays = holidays.map { it.trim() }.filter { it.isNotEmpty() }.distinct(),
            validUntil = validUntil?.trim()?.takeIf { it.isNotEmpty() },
            schedule = normalizedSchedule,
            studentSubgroups = normalizedSubgroups,
            stats = stats?.normalized(totalStudents)
        )
    }

    /** Ключ студента в общем потоке отметок: индекс подгруппы + ФИО. */
    fun studentKey(subgroupIndex: Int, studentName: String): String = "$subgroupIndex:$studentName"

    fun subgroupOf(subgroupIndex: Int, studentName: String): Subgroup =
        studentSubgroups[studentKey(subgroupIndex, studentName)] ?: Subgroup.NONE

    /** Показывать ли студента при выбранном фильтре: своя подгруппа или общий поток. */
    fun matchesFilter(subgroupIndex: Int, studentName: String, filter: SubgroupMode): Boolean {
        if (filter == SubgroupMode.ALL) return true
        val sg = subgroupOf(subgroupIndex, studentName)
        return sg == Subgroup.NONE || sg.name == filter.name
    }

    fun classModesForDay(weekNumber: Int, dayKey: String): List<SubgroupMode> =
        schedule.firstOrNull { it.weekNumber == weekNumber }?.classModes?.get(dayKey).orEmpty()

    fun classModeAt(weekNumber: Int, dayKey: String, classIndex: Int): SubgroupMode =
        classModesForDay(weekNumber, dayKey).getOrNull(classIndex) ?: SubgroupMode.ALL

    /** Копия с обновлённым режимом подгрупп у конкретной пары в базовом расписании. */
    fun withClassMode(weekNumber: Int, dayKey: String, classIndex: Int, mode: SubgroupMode): JournalConfig {
        val week = schedule.firstOrNull { it.weekNumber == weekNumber } ?: return this
        val classCount = week.days[dayKey].orEmpty().size
        if (classIndex !in 0 until classCount) return this
        val current = List(classCount) { i -> week.classModes[dayKey]?.getOrNull(i) ?: SubgroupMode.ALL }
        val updated = current.toMutableList().apply { this[classIndex] = mode }
        val newModes = week.classModes.toMutableMap().apply { this[dayKey] = updated }
        val newWeek = week.copy(classModes = newModes)
        val newSchedule = schedule.toMutableList().apply {
            val idx = indexOfFirst { it.weekNumber == weekNumber }
            if (idx >= 0) this[idx] = newWeek
        }
        return copy(schedule = newSchedule)
    }

    /** Копия с назначенной подгруппой студенту. NONE убирает привязку. */
    fun withStudentSubgroup(subgroupIndex: Int, studentName: String, subgroup: Subgroup): JournalConfig {
        val key = studentKey(subgroupIndex, studentName)
        val updated = studentSubgroups.toMutableMap()
        if (subgroup == Subgroup.NONE) updated.remove(key) else updated[key] = subgroup
        return copy(studentSubgroups = updated)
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
    val days: Map<String, List<String>> = emptyMap(),
    /**
     * Режим подгрупп для каждой пары дня: ключ — день недели (MONDAY…),
     * значение — список строго по числу пар дня. Пустая карта = все пары общие (ALL).
     */
    val classModes: Map<String, List<SubgroupMode>> = emptyMap()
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
    val reason: String? = null,
    /**
     * Отметки опоздания по парам: true — студент пришёл, но опоздал (статус ОП).
     * По умолчанию пусто, поэтому старые JSON (1.0–1.2.0) читаются без миграции.
     */
    val late: List<Boolean> = emptyList()
)

@Serializable
data class DailyAttendanceRecord(
    val date: String,
    val weekOverride: Int? = null,
    val classCountOverride: Int? = null,
    val customClasses: List<String>? = null,
    val studentMarks: Map<String, StudentDayMark> = emptyMap()
)

/**
 * Локальный оверлей для сборки personal: изменения подгрупп и режимов пар,
 * сделанные пользователем поверх встроенного preset.json. Хранится отдельно,
 * поэтому обновление приложения не сбрасывает пользовательские правки.
 */
@Serializable
data class PersonalConfigOverlay(
    val studentSubgroups: Map<String, Subgroup> = emptyMap(),
    val scheduleClassModes: Map<String, Map<String, List<SubgroupMode>>> = emptyMap()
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
