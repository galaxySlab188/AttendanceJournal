package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.JournalStats
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.WeekSchedule
import com.attendancejournal.app.data.storage.ConfigStorageHelper
import com.attendancejournal.app.domain.excel.BenchmarkDatasetFactory
import com.attendancejournal.app.domain.excel.CustomOoxmlExporter
import com.attendancejournal.app.domain.excel.ExcelReportBuilder
import com.attendancejournal.app.domain.excel.ExcelSanitizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ExcelAndStatsTest {

    @Test
    fun `custom ooxml exporter builds valid zip xml utf8 cyrillic totals and sanitizes formulas`() {
        val config = JournalConfig(
            groupName = "БГУ & <ИСиП-21>",
            referenceMonday = "2026-11-30",
            cycleLength = 2,
            referenceWeekNumber = 2,
            subgroups = listOf(
                SubgroupConfig(
                    name = "А",
                    students = listOf("=SUM(A1)", "+cmd", "@admin", "Иванова А. \"Цитата\"")
                )
            ),
            schedule = listOf(
                WeekSchedule(
                    weekNumber = 2,
                    days = mapOf("MONDAY" to listOf("08:30 Программирование", "10:15 Базы данных"))
                )
            ),
            stats = JournalStats(
                v = 1,
                n = 4,
                last = "2026-11-28",
                s = mapOf(
                    "0" to listOf(3, 1, 0),
                    "1" to listOf(2, 0, 2)
                )
            )
        ).normalized()

        val date = LocalDate.of(2026, 11, 30)
        val record = DailyAttendanceRecord(
            date = date.toString(),
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(0, "=SUM(A1)") to StudentDayMark(listOf(false, true), "УВ"),
                ScheduleCalculator.studentKey(0, "+cmd") to StudentDayMark(listOf(false, false), "НЕУВ")
            )
        )

        val dataset = ExcelReportBuilder.fromDayRecord(config, date, record, generatedDate = date)
        val bytesOut = ByteArrayOutputStream()
        CustomOoxmlExporter.export(dataset, bytesOut)
        val xlsxBytes = bytesOut.toByteArray()
        assertTrue(xlsxBytes.size > 1024)

        val entries = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(xlsxBytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                entries[entry.name] = zip.readBytes().toString(StandardCharsets.UTF_8)
                zip.closeEntry()
                entry = zip.nextEntry
            }
        }

        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("_rels/.rels"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/_rels/workbook.xml.rels"))
        assertTrue(entries.containsKey("xl/styles.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet2.xml"))

        // Parse every XML entry with strict DOM parser
        val dbf = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        entries.forEach { (name, xmlText) ->
            val doc = dbf.newDocumentBuilder().parse(ByteArrayInputStream(xmlText.toByteArray(StandardCharsets.UTF_8)))
            assertTrue("Empty XML root in $name", doc.documentElement.nodeName.isNotEmpty())
        }

        val sheet1 = entries.getValue("xl/worksheets/sheet1.xml")
        assertTrue(sheet1.contains("Ведомость посещаемости"))
        assertTrue(sheet1.contains("Итого (4 чел.)"))
        assertTrue(sheet1.contains("&amp;"))
        assertTrue(sheet1.contains("&lt;ИСиП-21&gt;"))

        // Formula injection neutralization checks
        assertTrue(sheet1.contains("&apos;=SUM(A1)"))
        assertTrue(sheet1.contains("&apos;+cmd"))
        assertTrue(sheet1.contains("&apos;@admin"))
        assertFalse(sheet1.contains("<t xml:space=\"preserve\">=SUM(A1)</t>"))
        assertFalse(sheet1.contains("<t xml:space=\"preserve\">+cmd</t>"))

        // Attendance status "---" starts with '-' and must also be formula-prefixed
        assertEquals("'- (НЕУВ)", ExcelSanitizer.sanitizeFormulaCell("- (НЕУВ)"))
    }

    @Test
    fun `stats contract supports legacy 1_0_2 without stats, duplicate guard, zero division, and reset`() {
        val legacy102Json = """
            {
              "groupName": "ИСиП-21",
              "referenceMonday": "2026-11-30",
              "cycleLength": 2,
              "referenceWeekNumber": 2,
              "subgroups": [{ "name": "А", "students": ["Абрамов А.", "Белова К."] }],
              "schedule": [{ "weekNumber": 2, "days": { "MONDAY": ["Пара 1", "Пара 2"] } }]
            }
        """.trimIndent()

        val loaded = ConfigStorageHelper.decodeConfig(legacy102Json).getOrThrow()
        assertNull(loaded.stats)

        val initialSummary = StatsCalculator.buildSummary(loaded)
        assertEquals(0, initialSummary.trackedSessions)
        assertEquals(100.0, initialSummary.averagePercent, 0.01)
        assertEquals(2, initialSummary.rows.size)

        val dayDate = "2026-11-30"
        val dayRecord = DailyAttendanceRecord(
            date = dayDate,
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(0, "Абрамов А.") to StudentDayMark(listOf(true, false), "УВ"),
                ScheduleCalculator.studentKey(0, "Белова К.") to StudentDayMark(listOf(false, false), "НЕУВ")
            )
        )

        val firstApply = StatsCalculator.applySessionToStats(loaded, dayDate, dayRecord)
        assertTrue(firstApply.applied)
        assertEquals(2, firstApply.stats.n)
        assertEquals(dayDate, firstApply.stats.last)
        assertEquals(listOf(1, 1, 0, 0), firstApply.stats.s["0"])
        assertEquals(listOf(0, 0, 2, 0), firstApply.stats.s["1"])

        val updatedConfig = loaded.copy(stats = firstApply.stats).normalized()
        // Duplicate date guard
        val duplicateApply = StatsCalculator.applySessionToStats(updatedConfig, dayDate, dayRecord)
        assertFalse(duplicateApply.applied)
        assertEquals(2, duplicateApply.stats.n)

        // JSON round-trip preserves stats block
        val encoded = ConfigStorageHelper.encodeConfig(updatedConfig)
        val decoded = ConfigStorageHelper.decodeConfig(encoded).getOrThrow()
        assertEquals(firstApply.stats, decoded.stats)

        // Reset clears counters for new semester
        val reset = StatsCalculator.resetStats(decoded)
        assertEquals(0, reset.n)
        assertEquals("", reset.last)
        assertEquals(listOf(0, 0, 0, 0), reset.s["0"])
    }

    @Test
    fun `benchmark dataset factory produces deterministic 30x30 and 100x90 presets`() {
        val ds30 = BenchmarkDatasetFactory.generatePreset(30, 30)
        val ds30Again = BenchmarkDatasetFactory.generatePreset(30, 30)
        assertEquals(30, ds30.rows.size)
        assertEquals(30, ds30.sessionColumnHeaders.size)
        assertEquals(ds30.rows, ds30Again.rows)

        val ds100 = BenchmarkDatasetFactory.generatePreset(100, 90)
        assertEquals(100, ds100.rows.size)
        assertEquals(90, ds100.sessionColumnHeaders.size)
    }
}
