package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.ExportFormatConfig
import com.attendancejournal.app.data.model.ExportMode
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.WeekSchedule
import com.attendancejournal.app.data.storage.ConfigLoadOutcome
import com.attendancejournal.app.data.storage.ConfigStorageHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.nio.file.Files
import java.time.LocalDate

class ScheduleAndFormatterTest {

    @Test
    fun `week number calculation handles positive negative and 3-week cycles`() {
        val refMonday = LocalDate.of(2026, 11, 30)

        assertEquals(2, ScheduleCalculator.calculateWeekNumber(refMonday, refMonday, 2, 2))
        assertEquals(2, ScheduleCalculator.calculateWeekNumber(refMonday.plusDays(5), refMonday, 2, 2))
        assertEquals(1, ScheduleCalculator.calculateWeekNumber(refMonday.plusDays(7), refMonday, 2, 2))
        assertEquals(1, ScheduleCalculator.calculateWeekNumber(refMonday.minusDays(7), refMonday, 2, 2))

        assertEquals(1, ScheduleCalculator.calculateWeekNumber(refMonday, refMonday, 1, 3))
        assertEquals(2, ScheduleCalculator.calculateWeekNumber(refMonday.plusDays(7), refMonday, 1, 3))
        assertEquals(3, ScheduleCalculator.calculateWeekNumber(refMonday.plusDays(14), refMonday, 1, 3))
        assertEquals(3, ScheduleCalculator.calculateWeekNumber(refMonday.minusDays(1), refMonday, 1, 3))
    }

    @Test
    fun `class count adjustment and reason reset behave as specified`() {
        val reasons = listOf("НЕУВ", "УВ", "ОСВ")
        val initial = StudentDayMark(marks = listOf(true, false, true), reason = "УВ")

        val expanded = ScheduleCalculator.adjustMarksForCount(initial, 5)
        assertEquals(listOf(true, false, true, true, true), expanded.marks)
        assertEquals("УВ", expanded.reason)

        val trimmed = ScheduleCalculator.adjustMarksForCount(expanded, 1)
        assertEquals(listOf(true), trimmed.marks)
        assertNull(trimmed.reason)

        val toggledAbsent = ScheduleCalculator.toggleWholeDay(null, 3, reasons.first())
        assertEquals(listOf(false, false, false), toggledAbsent.marks)
        assertEquals("НЕУВ", toggledAbsent.reason)

        val cycled1 = ScheduleCalculator.cycleReason(toggledAbsent, 3, reasons)
        assertEquals("УВ", cycled1.reason)
        val cycled2 = ScheduleCalculator.cycleReason(cycled1, 3, reasons)
        assertEquals("ОСВ", cycled2.reason)
        val cycled3 = ScheduleCalculator.cycleReason(cycled2, 3, reasons)
        assertNull(cycled3.reason)
        val cycled4 = ScheduleCalculator.cycleReason(cycled3, 3, reasons)
        assertEquals("НЕУВ", cycled4.reason)

        val backToPresent = ScheduleCalculator.toggleWholeDay(cycled1, 3, reasons.first())
        assertEquals(listOf(true, true, true), backToPresent.marks)
        assertNull(backToPresent.reason)
    }

    @Test
    fun `removing second class out of three preserves first and third marks and clears reason when no absences left`() {
        val initial = StudentDayMark(marks = listOf(true, false, true), reason = "НЕУВ")
        val afterRemovingMiddle = ScheduleCalculator.removeClassMarkAt(
            current = initial,
            removeIndex = 1,
            previousCount = 3
        )
        assertEquals(listOf(true, true), afterRemovingMiddle.marks)
        assertNull(afterRemovingMiddle.reason)

        val mixed = StudentDayMark(marks = listOf(false, true, false), reason = "УВ")
        val afterRemovingSecond = ScheduleCalculator.removeClassMarkAt(
            current = mixed,
            removeIndex = 1,
            previousCount = 3
        )
        assertEquals(listOf(false, false), afterRemovingSecond.marks)
        assertEquals("УВ", afterRemovingSecond.reason)
    }

    @Test
    fun `swapping classes swaps student marks accordingly`() {
        val initial = StudentDayMark(marks = listOf(false, true, true), reason = "УВ")
        val swapped = ScheduleCalculator.swapClassMarks(
            current = initial,
            fromIndex = 0,
            toIndex = 1,
            classCount = 3
        )
        assertEquals(listOf(true, false, true), swapped.marks)
        assertEquals("УВ", swapped.reason)
    }

    @Test
    fun `holiday date produces zero classes and reset restores base schedule`() {
        val config = JournalConfig(
            referenceMonday = "2026-11-30",
            cycleLength = 2,
            referenceWeekNumber = 2,
            holidays = listOf("2026-12-31"),
            validUntil = "2026-12-31",
            schedule = listOf(
                WeekSchedule(
                    weekNumber = 1,
                    days = mapOf("THURSDAY" to listOf("9:40 География", "11:20 Математика"))
                ),
                WeekSchedule(
                    weekNumber = 2,
                    days = mapOf("MONDAY" to listOf("9:40 Русский", "11:20 Химия"))
                )
            )
        ).normalized()

        val holidayDate = LocalDate.of(2026, 12, 31)
        val holidaySchedule = ScheduleCalculator.effectiveClassesForDay(
            config = config,
            date = holidayDate,
            record = DailyAttendanceRecord(date = holidayDate.toString())
        )
        assertTrue(holidaySchedule.isHoliday)
        assertEquals(emptyList<String>(), holidaySchedule.classes)

        val monday = LocalDate.of(2026, 11, 30)
        val customRecord = DailyAttendanceRecord(
            date = monday.toString(),
            customClasses = listOf("13:00 Замена")
        )
        val editedSchedule = ScheduleCalculator.effectiveClassesForDay(config, monday, customRecord)
        assertTrue(editedSchedule.isCustomEdited)
        assertEquals(listOf("13:00 Замена"), editedSchedule.classes)

        val resetRecord = customRecord.copy(customClasses = null, classCountOverride = null)
        val resetSchedule = ScheduleCalculator.effectiveClassesForDay(config, monday, resetRecord)
        assertFalse(resetSchedule.isCustomEdited)
        assertEquals(listOf("9:40 Русский", "11:20 Химия"), resetSchedule.classes)
    }

    @Test
    fun `formatter renders student template without empty brackets and supports absent only`() {
        val date = LocalDate.of(2026, 11, 30)
        val config = JournalConfig(
            groupName = "Тест",
            referenceMonday = "2026-11-30",
            cycleLength = 2,
            referenceWeekNumber = 2,
            subgroups = listOf(
                SubgroupConfig("ПОДГРУППА А", listOf("Иванов Иван")),
                SubgroupConfig("ПОДГРУППА Б", listOf("Петров Петр"))
            ),
            schedule = listOf(
                WeekSchedule(
                    weekNumber = 2,
                    days = mapOf("MONDAY" to listOf("9:40 Русский", "11:20 Химия", "13:00 Физика"))
                )
            ),
            exportFormat = ExportFormatConfig(
                includeDayOfWeek = true,
                includeDate = false,
                includeWeekNumber = false,
                includeClassesList = true,
                includeSubgroupHeaders = true,
                studentLineTemplate = "{num} {name} {marks}({reason})",
                includeFooterStats = false
            )
        ).normalized()

        val record = DailyAttendanceRecord(
            date = date.toString(),
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(1, "Петров Петр") to StudentDayMark(
                    marks = listOf(false, false, false),
                    reason = "УВ"
                )
            )
        )

        val full = JournalFormatter.format(config, date, record, ExportMode.FULL)
        val expectedFull = """
            Понедельник
            9:40 Русский
            11:20 Химия
            13:00 Физика
            ПОДГРУППА А
            1 Иванов Иван +++
            ПОДГРУППА Б
            2 Петров Петр ---(УВ)
        """.trimIndent()
        assertEquals(expectedFull, full)

        val absentOnly = JournalFormatter.format(config, date, record, ExportMode.ABSENT_ONLY)
        val expectedAbsentOnly = """
            Понедельник
            9:40 Русский
            11:20 Химия
            13:00 Физика
            ПОДГРУППА Б
            2 Петров Петр ---(УВ)
        """.trimIndent()
        assertEquals(expectedAbsentOnly, absentOnly)
    }

    @Test
    fun `legacy json without new fields and with unknown keys decodes safely`() {
        val legacyJson = """
            {
              "groupName": "Старая группа",
              "referenceMonday": "2026-09-07",
              "cycleLength": 2,
              "referenceWeekNumber": 1,
              "legacyUnusedField": "ignore-me",
              "subgroups": [
                { "name": "А", "students": ["Иванов И."] }
              ]
            }
        """.trimIndent()

        val parsed = ConfigStorageHelper.decodeConfig(legacyJson).getOrThrow()
        assertEquals("Старая группа", parsed.groupName)
        assertEquals(emptyList<String>(), parsed.holidays)
        assertNull(parsed.validUntil)
        assertEquals(2, parsed.schedule.size)
        assertEquals(listOf("НЕУВ", "УВ", "ОСВ"), parsed.reasons)
    }

    @Test
    fun `invalid import fails safely without overwriting existing config and corrupted config creates backup`() {
        val tempDir = Files.createTempDirectory("journal_storage_test").toFile()
        try {
            val configFile = tempDir.resolve("config.json")
            val validConfig = JournalConfig(
                groupName = "Сохранённая группа",
                holidays = listOf("2026-12-31"),
                validUntil = "2026-12-31"
            ).normalized()
            ConfigStorageHelper.writeTextAtomically(configFile, ConfigStorageHelper.encodeConfig(validConfig))

            val brokenImportResult = ConfigStorageHelper.importAndPersistConfig("{ broken json", configFile)
            assertTrue(brokenImportResult.isFailure)

            val reloaded = ConfigStorageHelper.loadUniversalConfigFile(configFile) {
                DemoDataFactory.createEmptyTemplate()
            }
            assertTrue(reloaded is ConfigLoadOutcome.Loaded)
            assertEquals("Сохранённая группа", (reloaded as ConfigLoadOutcome.Loaded).config.groupName)

            configFile.writeText("{ corrupted on disk", Charsets.UTF_8)
            val corruptedOutcome = ConfigStorageHelper.loadUniversalConfigFile(configFile) {
                DemoDataFactory.createEmptyTemplate()
            }
            assertTrue(corruptedOutcome is ConfigLoadOutcome.Corrupted)
            val backupFile = tempDir.resolve("config.json.bak")
            assertTrue(backupFile.exists())
            assertEquals("{ corrupted on disk", backupFile.readText(Charsets.UTF_8))

            val oversized = ByteArray(ConfigStorageHelper.MAX_IMPORT_BYTES + 10) { 'a'.code.toByte() }
            val oomCheck = runCatching {
                ConfigStorageHelper.readStreamWithLimit(ByteArrayInputStream(oversized))
            }
            assertTrue(oomCheck.isFailure)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun `preset example json parses cleanly with validUntil and holidays`() {
        val candidates = listOf(
            java.io.File("src/personal/preset.example.json"),
            java.io.File("app/src/personal/preset.example.json")
        )
        val exampleFile = candidates.firstOrNull { it.exists() }
            ?: error("preset.example.json not found")
        val parsed = ConfigStorageHelper.decodeConfig(exampleFile.readText(Charsets.UTF_8)).getOrThrow()
        assertEquals("2026-12-31", parsed.validUntil)
        assertEquals(listOf("2026-12-31"), parsed.holidays)
        assertTrue(parsed.subgroups.sumOf { it.students.size } > 0)
    }
}
