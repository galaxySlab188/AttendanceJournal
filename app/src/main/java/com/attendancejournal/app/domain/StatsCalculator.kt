package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.JournalStats
import com.attendancejournal.app.data.model.SubgroupMode
import kotlin.math.roundToInt

enum class StatsSortMode {
    LIST_ORDER,
    ALPHABETICAL,
    PERCENT_ASC,
    ABSENCES_DESC
}

data class StudentStatsRow(
    val index: Int,
    val name: String,
    val present: Int,
    val late: Int,
    val excused: Int,
    val unexcused: Int
) {
    val total: Int get() = present + late + excused + unexcused
    val totalAbsences: Int get() = excused + unexcused
    val attendancePercent: Double
        get() = if (total > 0) {
            (((present + late).toDouble() / total.toDouble()) * 1000.0).roundToInt() / 10.0
        } else {
            100.0
        }
}

data class GroupStatsSummary(
    val trackedSessions: Int,
    val lastSessionDate: String,
    val averagePercent: Double,
    val rows: List<StudentStatsRow>
)

data class ApplyStatsResult(
    val stats: JournalStats,
    val applied: Boolean,
    val message: String
)

object StatsCalculator {

    // WHY: Уважительные причины ("УВ", "ОСВ", "БОЛ") отделяются от неуважительных ("НЕУВ" / без причины).
    fun isExcusedReason(reason: String?): Boolean {
        val norm = reason?.trim()?.uppercase().orEmpty()
        if (norm.isEmpty() || norm.startsWith("НЕУВ")) return false
        return norm == "УВ" || norm == "ОСВ" || norm.startsWith("УВ ") ||
            norm.startsWith("ОСВ ") || norm.startsWith("БОЛ") || norm.startsWith("СПРАВ")
    }

    private fun flatStudentPairs(config: JournalConfig): List<Pair<Int, String>> {
        val flat = mutableListOf<Pair<Int, String>>()
        config.subgroups.forEachIndexed { sgIdx, sg ->
            sg.students.forEach { name -> flat += sgIdx to name }
        }
        return flat
    }

    fun buildSummary(
        config: JournalConfig,
        sortMode: StatsSortMode = StatsSortMode.LIST_ORDER,
        filter: SubgroupMode = SubgroupMode.ALL
    ): GroupStatsSummary {
        val flat = flatStudentPairs(config)
        val stats = (config.stats ?: JournalStats()).normalized(flat.size)

        val rows = flat.mapIndexed { globalIdx, (sgIdx, name) ->
            val quad = stats.s[globalIdx.toString()] ?: listOf(0, 0, 0, 0)
            StudentStatsRow(
                index = globalIdx,
                name = name,
                present = quad.getOrElse(0) { 0 }.coerceAtLeast(0),
                excused = quad.getOrElse(1) { 0 }.coerceAtLeast(0),
                unexcused = quad.getOrElse(2) { 0 }.coerceAtLeast(0),
                late = quad.getOrElse(3) { 0 }.coerceAtLeast(0)
            )
        }.filterIndexed { globalIdx, _ ->
            config.matchesFilter(flat[globalIdx].first, flat[globalIdx].second, filter)
        }

        val sorted = when (sortMode) {
            StatsSortMode.LIST_ORDER -> rows
            StatsSortMode.ALPHABETICAL -> rows.sortedBy { it.name.lowercase() }
            StatsSortMode.PERCENT_ASC -> rows.sortedWith(compareBy<StudentStatsRow> { it.attendancePercent }.thenBy { it.index })
            StatsSortMode.ABSENCES_DESC -> rows.sortedWith(compareByDescending<StudentStatsRow> { it.totalAbsences }.thenBy { it.index })
        }

        val avgPct = if (rows.isNotEmpty() && rows.any { it.total > 0 }) {
            val attended = rows.sumOf { it.present + it.late }
            val totalSlots = rows.sumOf { it.total }
            if (totalSlots > 0) ((attended.toDouble() / totalSlots.toDouble()) * 1000.0).roundToInt() / 10.0 else 100.0
        } else {
            100.0
        }

        return GroupStatsSummary(
            trackedSessions = stats.n,
            lastSessionDate = stats.last,
            averagePercent = avgPct,
            rows = sorted
        )
    }

    fun applySessionToStats(
        config: JournalConfig,
        sessionDateIso: String,
        record: DailyAttendanceRecord,
        filter: SubgroupMode = SubgroupMode.ALL
    ): ApplyStatsResult {
        val flatNames = flatStudentPairs(config)
        val current = (config.stats ?: JournalStats()).normalized(flatNames.size)
        val cleanDate = sessionDateIso.trim()
        if (cleanDate.isEmpty()) {
            return ApplyStatsResult(current, applied = false, message = "Не указана дата сессии.")
        }
        if (current.committed.contains(cleanDate) || current.last == cleanDate) {
            return ApplyStatsResult(
                stats = current,
                applied = false,
                message = "Сессия $cleanDate уже учтена в статистике."
            )
        }

        val schedule = ScheduleCalculator.effectiveClassesForDay(
            config = config,
            date = ScheduleCalculator.parseDateOrDefault(cleanDate),
            record = record
        )
        val classCount = schedule.classes.size
        if (classCount <= 0) {
            return ApplyStatsResult(
                stats = current,
                applied = false,
                message = "На $cleanDate нет пар для учёта в статистике."
            )
        }

        val updatedMap = current.s.toMutableMap()
        flatNames.forEachIndexed { idx, (sgIdx, studentName) ->
            if (!config.matchesFilter(sgIdx, studentName, filter)) {
                return@forEachIndexed
            }
            val prev = updatedMap[idx.toString()] ?: listOf(0, 0, 0, 0)
            var p = prev.getOrElse(0) { 0 }.coerceAtLeast(0)
            var e = prev.getOrElse(1) { 0 }.coerceAtLeast(0)
            var u = prev.getOrElse(2) { 0 }.coerceAtLeast(0)
            var l = prev.getOrElse(3) { 0 }.coerceAtLeast(0)

            val mark = ScheduleCalculator.resolveStudentMark(record, sgIdx, studentName, classCount)
            val relevantIndices = ScheduleCalculator.relevantClassIndices(
                classModes = schedule.classModes,
                classCount = classCount,
                subgroup = config.subgroupOf(sgIdx, studentName)
            )
            val excusedDay = isExcusedReason(mark.reason)
            relevantIndices.forEach { i ->
                val isPresent = mark.marks.getOrNull(i) != false
                when {
                    !isPresent -> if (excusedDay) e += 1 else u += 1
                    mark.late.getOrNull(i) == true -> l += 1
                    else -> p += 1
                }
            }
            updatedMap[idx.toString()] = listOf(p, e, u, l)
        }

        val nextStats = JournalStats(
            v = 1,
            n = current.n + classCount,
            last = cleanDate,
            s = updatedMap,
            committed = (current.committed + cleanDate).distinct()
        ).normalized(flatNames.size)

        return ApplyStatsResult(
            stats = nextStats,
            applied = true,
            message = "Учтено занятий: $classCount (всего: ${nextStats.n})."
        )
    }

    fun resetStats(config: JournalConfig): JournalStats {
        val totalStudents = config.subgroups.sumOf { it.students.size }
        return JournalStats(v = 1, n = 0, last = "", s = emptyMap()).normalized(totalStudents)
    }
}