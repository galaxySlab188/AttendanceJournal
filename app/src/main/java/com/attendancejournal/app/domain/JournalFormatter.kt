package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.ExportMode
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.data.model.toRussianName
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object JournalFormatter {

    private val dateFormatter: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
    private val parenReasonRegex = Regex("""\s*\(\s*\{reason\}\s*\)""")
    private val bareReasonRegex = Regex("""\s*\{reason\}""")

    fun format(
        config: JournalConfig,
        date: LocalDate,
        record: DailyAttendanceRecord,
        exportMode: ExportMode,
        filter: SubgroupMode = SubgroupMode.ALL
    ): String {
        val daySchedule = ScheduleCalculator.effectiveClassesForDay(config, date, record)
        val classCount = daySchedule.classes.size
        val format = config.exportFormat
        val lines = mutableListOf<String>()

        val headerParts = buildList {
            if (format.includeDayOfWeek) add(date.dayOfWeek.toRussianName())
            if (format.includeDate) add(date.format(dateFormatter))
            if (format.includeWeekNumber) add("${daySchedule.activeWeekNumber} неделя")
        }
        if (headerParts.isNotEmpty()) {
            lines += headerParts.joinToString(" • ")
        }

        if (format.includeClassesList && daySchedule.classes.isNotEmpty()) {
            daySchedule.classes.forEach { classTitle ->
                lines += classTitle
            }
        }

        var globalNum = 0
        var totalStudents = 0
        var presentStudents = 0
        var lateStudents = 0

        config.subgroups.forEachIndexed { subgroupIndex, subgroup ->
            val subgroupLines = mutableListOf<String>()
            subgroup.students.forEach { studentName ->
                // Вторая подгруппа не попадает в сводку выбранной подгруппы:
                // отсутствующих по чужой паре в отчёт не заносим.
                if (!config.matchesFilter(subgroupIndex, studentName, filter)) {
                    return@forEach
                }
                globalNum += 1
                totalStudents += 1

                val mark = ScheduleCalculator.resolveStudentMark(
                    record = record,
                    subgroupIndex = subgroupIndex,
                    studentName = studentName,
                    classCount = classCount
                )
                val hasAbsence = mark.marks.any { !it }
                if (!hasAbsence) {
                    presentStudents += 1
                }
                lateStudents += mark.marks.indices.count { i ->
                    mark.marks[i] && mark.late.getOrNull(i) == true
                }

                if (exportMode == ExportMode.ABSENT_ONLY && !hasAbsence) {
                    return@forEach
                }

                val marksStr = mark.marks.mapIndexed { i, isPresent ->
                    when {
                        !isPresent -> config.absentSymbol
                        mark.late.getOrNull(i) == true -> config.lateSymbol
                        else -> config.presentSymbol
                    }
                }.joinToString("")
                val reasonStr = if (hasAbsence) mark.reason?.trim().orEmpty() else ""
                subgroupLines += renderStudentLine(
                    template = format.studentLineTemplate,
                    num = globalNum,
                    name = studentName,
                    marks = marksStr,
                    reason = reasonStr
                )
            }

            if (subgroupLines.isNotEmpty()) {
                if (format.includeSubgroupHeaders && subgroup.name.isNotBlank()) {
                    lines += subgroup.name
                }
                lines += subgroupLines
            }
        }

        if (format.includeFooterStats && totalStudents > 0) {
            lines += "Присутствуют: $presentStudents/$totalStudents"
            if (lateStudents > 0) {
                lines += "Опоздали (ОП): $lateStudents"
            }
        }

        return lines.joinToString("\n")
    }

    fun renderStudentLine(
        template: String,
        num: Int,
        name: String,
        marks: String,
        reason: String
    ): String {
        val base = template.ifBlank { "{num} {name} {marks}({reason})" }
        val withReason = if (reason.isBlank()) {
            base.replace(parenReasonRegex, "").replace(bareReasonRegex, "")
        } else {
            base.replace("{reason}", reason)
        }
        return withReason
            .replace("{num}", num.toString())
            .replace("{name}", name)
            .replace("{marks}", marks)
            .replace(Regex(" {2,}"), " ")
            .trimEnd()
    }
}
