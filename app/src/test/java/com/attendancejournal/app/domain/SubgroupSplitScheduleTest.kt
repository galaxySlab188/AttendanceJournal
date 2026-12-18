package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.ExportMode
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.Subgroup
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.data.model.WeekSchedule
import com.attendancejournal.app.domain.excel.ExcelReportBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SubgroupSplitScheduleTest {

    private val date: LocalDate = LocalDate.of(2026, 11, 30) // понедельник, 1-я неделя

    private fun config(): JournalConfig = JournalConfig(
        groupName = "ИСиП-21",
        referenceMonday = "2026-11-30",
        cycleLength = 2,
        referenceWeekNumber = 1,
        subgroups = listOf(
            SubgroupConfig("ПОДГРУППА А", listOf("Иванов Иван")),
            SubgroupConfig("ПОДГРУППА Б", listOf("Петров Пётр"))
        ),
        schedule = listOf(
            WeekSchedule(
                weekNumber = 1,
                days = mapOf(
                    "MONDAY" to listOf("9:40 Математика", "11:20 Физика")
                )
            )
        ),
        studentSubgroups = mapOf(
            "0:Иванов Иван" to Subgroup.GROUP_A,
            "1:Петров Пётр" to Subgroup.GROUP_B
        )
    ).normalized()
        .withClassMode(1, "MONDAY", 0, SubgroupMode.GROUP_A)
        .withClassMode(1, "MONDAY", 1, SubgroupMode.GROUP_B)

    @Test
    fun `relevant class indices depend on student subgroup and class mode`() {
        val modes = listOf(SubgroupMode.GROUP_A, SubgroupMode.GROUP_B)
        assertEquals(listOf(0), ScheduleCalculator.relevantClassIndices(modes, 2, Subgroup.GROUP_A))
        assertEquals(listOf(1), ScheduleCalculator.relevantClassIndices(modes, 2, Subgroup.GROUP_B))
        assertEquals(listOf(0, 1), ScheduleCalculator.relevantClassIndices(modes, 2, Subgroup.NONE))

        val mixed = listOf(SubgroupMode.ALL, SubgroupMode.GROUP_B)
        assertEquals(listOf(0), ScheduleCalculator.relevantClassIndices(mixed, 2, Subgroup.GROUP_A))
        assertEquals(listOf(0, 1), ScheduleCalculator.relevantClassIndices(mixed, 2, Subgroup.GROUP_B))

        assertEquals(listOf(0), ScheduleCalculator.classIndicesForFilter(modes, 2, SubgroupMode.GROUP_A))
        assertEquals(listOf(1), ScheduleCalculator.classIndicesForFilter(modes, 2, SubgroupMode.GROUP_B))
        assertEquals(listOf(0, 1), ScheduleCalculator.classIndicesForFilter(modes, 2, SubgroupMode.ALL))
    }

    @Test
    fun `split day marks and absences are only counted for the student's own class`() {
        val record = DailyAttendanceRecord(
            date = date.toString(),
            studentMarks = mapOf(
                // Группа А: отсутствовала на чужой (Б) паре — это не должно считаться.
                ScheduleCalculator.studentKey(0, "Иванов Иван") to StudentDayMark(
                    marks = listOf(true, false),
                    reason = "НЕУВ"
                ),
                // Группа Б: отметка только по своей паре.
                ScheduleCalculator.studentKey(1, "Петров Пётр") to StudentDayMark(
                    marks = listOf(true, true),
                    reason = null
                )
            )
        )

        val formattedAll = JournalFormatter.format(config(), date, record, ExportMode.FULL)
        assertTrue(formattedAll.contains("9:40 Математика"))
        assertTrue(formattedAll.contains("11:20 Физика"))
        assertTrue(formattedAll.contains("1 Иванов Иван +"))
        assertTrue(formattedAll.contains("2 Петров Пётр +"))
        assertFalse(formattedAll.contains("НЕУВ"))

        val formattedA = JournalFormatter.format(
            config(), date, record, ExportMode.FULL, SubgroupMode.GROUP_A
        )
        assertTrue(formattedA.contains("9:40 Математика"))
        assertFalse(formattedA.contains("11:20 Физика"))
        assertTrue(formattedA.contains("Иванов Иван"))
        assertFalse(formattedA.contains("Петров Пётр"))
    }

    @Test
    fun `whole day toggle only touches relevant classes of the student`() {
        val onlyA = listOf(0)
        val toggledAbsent = ScheduleCalculator.toggleWholeDay(
            current = StudentDayMark(marks = listOf(true, true), late = listOf(false, false)),
            classCount = 2,
            defaultReason = "НЕУВ",
            indices = onlyA
        )
        assertEquals(listOf(false, true), toggledAbsent.marks)
        assertEquals("НЕУВ", toggledAbsent.reason)

        val toggledBack = ScheduleCalculator.toggleWholeDay(
            current = toggledAbsent,
            classCount = 2,
            defaultReason = "НЕУВ",
            indices = onlyA
        )
        assertEquals(listOf(true, true), toggledBack.marks)
        assertEquals(null, toggledBack.reason)
    }

    @Test
    fun `stats and excel use relevant classes for split day`() {
        val record = DailyAttendanceRecord(
            date = date.toString(),
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(0, "Иванов Иван") to StudentDayMark(
                    marks = listOf(false, false),
                    reason = "НЕУВ"
                ),
                ScheduleCalculator.studentKey(1, "Петров Пётр") to StudentDayMark(
                    marks = listOf(true, true),
                    reason = null
                )
            )
        )

        val stats = StatsCalculator.applySessionToStats(config(), date.toString(), record, SubgroupMode.ALL)
        assertTrue(stats.applied)
        assertEquals(listOf(0, 0, 1, 0), stats.stats.s["0"])
        assertEquals(listOf(1, 0, 0, 0), stats.stats.s["1"])

        val dataset = ExcelReportBuilder.fromDayRecord(config(), date, record)
        val rows = dataset.rows
        assertEquals(2, rows.size)
        assertEquals(listOf("-"), rows[0].sessionStatuses)
        assertEquals(listOf("+"), rows[1].sessionStatuses)
        assertEquals(1, rows[0].totalAbsences)
        assertEquals(0, rows[1].totalAbsences)
    }
}
