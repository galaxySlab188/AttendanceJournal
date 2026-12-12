package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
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

class LateStatusTest {

    private fun config(): JournalConfig = JournalConfig(
        groupName = "Тест-ОП",
        referenceMonday = "2026-11-02",
        subgroups = listOf(SubgroupConfig("ПОДГРУППА А", listOf("Иванов Иван"))),
        schedule = listOf(
            WeekSchedule(weekNumber = 1, days = mapOf("MONDAY" to listOf("П1", "П2", "П3")))
        )
    ).normalized()

    private fun record(): DailyAttendanceRecord = DailyAttendanceRecord(
        date = "2026-11-02",
        customClasses = listOf("П1", "П2", "П3"),
        studentMarks = mapOf(
            "0:Иванов Иван" to StudentDayMark(
                marks = listOf(true, true, false),
                reason = "НЕУВ",
                late = listOf(false, true, false)
            )
        )
    )

    @Test
    fun `tri-state cycle goes present late absent present`() {
        var mark: StudentDayMark? = null
        mark = ScheduleCalculator.cycleClassStatus(mark, 0, 3, "НЕУВ")
        assertEquals(ScheduleCalculator.ClassStatus.LATE, ScheduleCalculator.statusOf(mark, 0))
        mark = ScheduleCalculator.cycleClassStatus(mark, 0, 3, "НЕУВ")
        assertEquals(ScheduleCalculator.ClassStatus.ABSENT, ScheduleCalculator.statusOf(mark, 0))
        mark = ScheduleCalculator.cycleClassStatus(mark, 0, 3, "НЕУВ")
        assertEquals(ScheduleCalculator.ClassStatus.PRESENT, ScheduleCalculator.statusOf(mark, 0))
    }

    @Test
    fun `stats count present late and absent separately`() {
        val cfg = config()
        val rec = record()
        val res = StatsCalculator.applySessionToStats(cfg, rec.date, rec, SubgroupMode.ALL)
        assertTrue(res.applied)
        // [присутствовал, уважительные, неуважительные, опоздал]
        assertEquals(listOf(1, 0, 1, 1), res.stats.s["0"])
    }

    @Test
    fun `formatter marks late students with the late symbol`() {
        val cfg = config()
        val text = JournalFormatter.format(
            config = cfg,
            date = LocalDate.of(2026, 11, 2),
            record = record(),
            exportMode = com.attendancejournal.app.data.model.ExportMode.FULL
        )
        assertTrue("ОП должен присутствовать в сводке: $text", text.contains("ОП"))
        assertTrue(text.contains("Опоздали (ОП): 1"))
    }

    @Test
    fun `xlsx round trip preserves the late status`() {
        val cfg = config()
        val out = ByteArrayOutputStream()
        CustomOoxmlExporter.exportMultiDay(cfg, listOf(record()), SubgroupMode.ALL, out)

        val imported = CustomOoxmlImporter.parse(ByteArrayInputStream(out.toByteArray()))
        val mark = imported.records.first().studentMarks["0:Иванов Иван"]
        assertEquals(listOf(true, true, false), mark?.marks)
        assertEquals(listOf(false, true, false), mark?.late)
        assertEquals("НЕУВ", mark?.reason)
    }
}