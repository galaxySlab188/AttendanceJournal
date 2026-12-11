package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.Subgroup
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.data.model.WeekSchedule
import com.attendancejournal.app.domain.excel.CustomOoxmlExporter
import com.attendancejournal.app.domain.excel.CustomOoxmlImporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

class MultiDayXlsxRoundTripTest {

    private fun config(): JournalConfig = JournalConfig(
        groupName = "ИСиП-21",
        referenceMonday = "2026-11-02",
        cycleLength = 2,
        referenceWeekNumber = 1,
        subgroups = listOf(
            SubgroupConfig("ПОДГРУППА А", listOf("Иванов Иван", "Петрова Анна")),
            SubgroupConfig("ПОДГРУППА Б", listOf("Сидоров Пётр"))
        ),
        schedule = listOf(
            WeekSchedule(
                weekNumber = 1,
                days = mapOf("MONDAY" to listOf("9:40 Пара 1", "11:20 Пара 2", "13:00 Пара 3"))
            )
        ),
        studentSubgroups = mapOf(
            "0:Иванов Иван" to Subgroup.GROUP_A,
            "0:Петрова Анна" to Subgroup.GROUP_A,
            "1:Сидоров Пётр" to Subgroup.GROUP_B
        )
    ).normalized()

    private fun records(): List<DailyAttendanceRecord> {
        val classes = listOf("9:40 Пара 1", "11:20 Пара 2", "13:00 Пара 3")
        return (0 until 12).map { i ->
            val date = LocalDate.of(2026, 11, 2).plusDays(i.toLong())
            DailyAttendanceRecord(
                date = date.toString(),
                customClasses = classes,
                studentMarks = mapOf(
                    "0:Иванов Иван" to StudentDayMark(listOf(true, false, true), "НЕУВ"),
                    "0:Петрова Анна" to StudentDayMark(listOf(true, true, false), "УВ"),
                    "1:Сидоров Пётр" to StudentDayMark(listOf(false, false, false), "НЕУВ")
                )
            )
        }
    }

    @Test
    fun `multi-day export and import round trip preserves 12 days marks reasons and subgroups`() {
        val config = config()
        val source = records()

        val bytesOut = ByteArrayOutputStream()
        CustomOoxmlExporter.exportMultiDay(config, source, SubgroupMode.ALL, bytesOut)
        val bytes = bytesOut.toByteArray()
        assertTrue("xlsx должен быть непустым", bytes.size > 1024)

        val imported = CustomOoxmlImporter.parse(ByteArrayInputStream(bytes))

        assertEquals(12, imported.dates.size)
        assertEquals(source.map { it.date }.sorted(), imported.dates)
        assertEquals(3, imported.studentCount)
        assertEquals("GROUP_A", imported.studentSubgroups["0:Иванов Иван"])
        assertEquals("GROUP_B", imported.studentSubgroups["1:Сидоров Пётр"])
        assertEquals("ИСиП-21", imported.groupName)

        val firstDay = imported.records.first { it.date == "2026-11-02" }
        assertEquals(listOf("9:40 Пара 1", "11:20 Пара 2", "13:00 Пара 3"), firstDay.customClasses)
        assertEquals(listOf(true, false, true), firstDay.studentMarks["0:Иванов Иван"]?.marks)
        assertEquals("НЕУВ", firstDay.studentMarks["0:Иванов Иван"]?.reason)
        assertEquals(listOf(true, true, false), firstDay.studentMarks["0:Петрова Анна"]?.marks)
        assertEquals("УВ", firstDay.studentMarks["0:Петрова Анна"]?.reason)
        assertEquals(listOf(false, false, false), firstDay.studentMarks["1:Сидоров Пётр"]?.marks)

        val lastDay = imported.records.first { it.date == "2026-11-13" }
        assertEquals(3, lastDay.studentMarks.size)
    }

    @Test
    fun `subgroup filter exports only selected subgroup students`() {
        val config = config()
        val bytesOut = ByteArrayOutputStream()
        CustomOoxmlExporter.exportMultiDay(config, records(), SubgroupMode.GROUP_A, bytesOut)

        val imported = CustomOoxmlImporter.parse(ByteArrayInputStream(bytesOut.toByteArray()))
        assertEquals(2, imported.studentCount)
        val day = imported.records.first()
        assertTrue(day.studentMarks.containsKey("0:Иванов Иван"))
        assertTrue(day.studentMarks.containsKey("0:Петрова Анна"))
        assertEquals(false, day.studentMarks.containsKey("1:Сидоров Пётр"))
    }
}