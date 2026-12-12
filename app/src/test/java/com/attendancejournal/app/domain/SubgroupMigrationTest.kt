package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.ExportMode
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.JournalStats
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.Subgroup
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.data.model.WeekSchedule
import com.attendancejournal.app.data.storage.ConfigStorageHelper
import com.attendancejournal.app.domain.excel.ExcelReportBuilder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class SubgroupMigrationTest {

    private fun sampleConfig(): JournalConfig = JournalConfig(
        groupName = "ИСиП-21",
        referenceMonday = "2026-11-30",
        cycleLength = 2,
        referenceWeekNumber = 2,
        subgroups = listOf(
            SubgroupConfig("ПОДГРУППА А", listOf("Иванов Иван", "Петрова Анна")),
            SubgroupConfig("ПОДГРУППА Б", listOf("Сидоров Пётр", "Кузнецова Мария"))
        ),
        schedule = listOf(
            WeekSchedule(
                weekNumber = 2,
                days = mapOf("MONDAY" to listOf("9:40 Русский", "11:20 Химия", "13:00 Физика"))
            )
        ),
        studentSubgroups = mapOf(
            "0:Иванов Иван" to Subgroup.GROUP_A,
            "0:Петрова Анна" to Subgroup.GROUP_A,
            "1:Сидоров Пётр" to Subgroup.GROUP_B,
            "1:Кузнецова Мария" to Subgroup.GROUP_B
        )
    ).normalized()

    @Test
    fun `legacy 1_1_0 config without subgroup fields loads as common stream without data loss`() {
        val legacy = """
            {
              "groupName": "ИСиП-21",
              "referenceMonday": "2026-11-30",
              "cycleLength": 2,
              "referenceWeekNumber": 2,
              "subgroups": [
                { "name": "ПОДГРУППА А", "students": ["Иванов Иван", "Петрова Анна"] },
                { "name": "ПОДГРУППА Б", "students": ["Сидоров Пётр", "Кузнецова Мария"] }
              ],
              "schedule": [
                { "weekNumber": 2, "days": { "MONDAY": ["9:40 Русский", "11:20 Химия", "13:00 Физика"] } }
              ],
              "stats": {
                "v": 1, "n": 12, "last": "2026-11-23",
                "s": { "0": [5, 1, 0], "1": [4, 0, 2], "2": [6, 0, 0], "3": [3, 1, 2] }
              }
            }
        """.trimIndent()

        val parsed = ConfigStorageHelper.decodeConfig(legacy).getOrThrow()

        // Новые поля отсутствуют — принимаются значения по умолчанию.
        assertTrue(parsed.studentSubgroups.isEmpty())
        assertTrue(parsed.schedule.all { it.classModes.isEmpty() })

        // Накопленная статистика за семестр сохранена без потерь.
        assertEquals(12, parsed.stats?.n)
        assertEquals("2026-11-23", parsed.stats?.last)
        assertEquals(listOf(5, 1, 0, 0), parsed.stats?.s?.get("0"))
        assertEquals(listOf(3, 1, 2, 0), parsed.stats?.s?.get("3"))

        // Отсутствие привязки трактуется как общий поток: фильтры ничего не теряют.
        assertTrue(parsed.matchesFilter(0, "Иванов Иван", SubgroupMode.GROUP_A))
        assertTrue(parsed.matchesFilter(1, "Сидоров Пётр", SubgroupMode.GROUP_A))
        assertTrue(parsed.matchesFilter(1, "Сидоров Пётр", SubgroupMode.GROUP_B))
    }

    @Test
    fun `legacy attendance record without subgroup data round-trips as common stream`() {
        val legacyRecord = """
            {
              "date": "2026-11-30",
              "studentMarks": {
                "0:Иванов Иван": { "marks": [false, true, true], "reason": "НЕУВ" }
              }
            }
        """.trimIndent()

        val record = ConfigStorageHelper.json.decodeFromString(
            DailyAttendanceRecord.serializer(),
            legacyRecord
        )
        assertEquals("2026-11-30", record.date)
        assertEquals(3, record.studentMarks["0:Иванов Иван"]?.marks?.size)
        assertNull(record.customClasses)
    }

    @Test
    fun `new subgroup fields survive json round-trip`() {
        val config = sampleConfig().withClassMode(2, "MONDAY", 1, SubgroupMode.GROUP_A)
        val encoded = ConfigStorageHelper.encodeConfig(config)
        val decoded = ConfigStorageHelper.decodeConfig(encoded).getOrThrow()

        assertEquals(Subgroup.GROUP_A, decoded.subgroupOf(0, "Иванов Иван"))
        assertEquals(Subgroup.GROUP_B, decoded.subgroupOf(1, "Сидоров Пётр"))
        assertEquals(SubgroupMode.GROUP_A, decoded.classModeAt(2, "MONDAY", 1))
        assertEquals(SubgroupMode.ALL, decoded.classModeAt(2, "MONDAY", 0))
    }

    @Test
    fun `formatter with group a filter omits group b students`() {
        val date = LocalDate.of(2026, 11, 30)
        val config = sampleConfig()
        val record = DailyAttendanceRecord(
            date = date.toString(),
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(1, "Сидоров Пётр") to StudentDayMark(listOf(false, false, false), "УВ")
            )
        )

        val groupA = JournalFormatter.format(config, date, record, ExportMode.FULL, SubgroupMode.GROUP_A)
        assertTrue(groupA.contains("Иванов Иван"))
        assertTrue(groupA.contains("Петрова Анна"))
        assertFalse(groupA.contains("Сидоров Пётр"))
        assertFalse(groupA.contains("Кузнецова Мария"))
        // Чужая подгруппа не попадает в прогульщики: УВ не должен появиться.
        assertFalse(groupA.contains("УВ"))

        val groupB = JournalFormatter.format(config, date, record, ExportMode.FULL, SubgroupMode.GROUP_B)
        assertTrue(groupB.contains("Сидоров Пётр"))
        assertFalse(groupB.contains("Иванов Иван"))
    }

    @Test
    fun `stats accumulation respects subgroup filter and never marks the other subgroup absent`() {
        val date = "2026-11-30"
        val config = sampleConfig()
        val record = DailyAttendanceRecord(
            date = date,
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(1, "Сидоров Пётр") to StudentDayMark(listOf(false, false, false), "НЕУВ")
            )
        )

        val result = StatsCalculator.applySessionToStats(config, date, record, SubgroupMode.GROUP_A)
        assertTrue(result.applied)
        // Студенты группы Б (индексы 2,3) не тронуты — по нулям.
        assertEquals(listOf(0, 0, 0, 0), result.stats.s["2"])
        assertEquals(listOf(0, 0, 0, 0), result.stats.s["3"])
        // Группа А учтена как присутствующая.
        assertEquals(listOf(3, 0, 0, 0), result.stats.s["0"])
        assertEquals(listOf(3, 0, 0, 0), result.stats.s["1"])
    }

    @Test
    fun `excel dataset with subgroup filter contains only the selected subgroup rows`() {
        val date = LocalDate.of(2026, 11, 30)
        val config = sampleConfig()
        val record = DailyAttendanceRecord(
            date = date.toString(),
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(1, "Сидоров Пётр") to StudentDayMark(listOf(false, false, false), "НЕУВ")
            )
        )

        val dataset = ExcelReportBuilder.fromDayRecord(config, date, record, filter = SubgroupMode.GROUP_A)
        val names = dataset.rows.map { it.studentName }
        assertEquals(listOf("Иванов Иван", "Петрова Анна"), names)
        assertTrue(dataset.rows.all { it.totalAbsences == 0 })
    }

    @Test
    fun `student subgroup assignment can be changed and cleared`() {
        val base = sampleConfig()
        val moved = base.withStudentSubgroup(0, "Иванов Иван", Subgroup.GROUP_B)
        assertEquals(Subgroup.GROUP_B, moved.subgroupOf(0, "Иванов Иван"))

        val cleared = moved.withStudentSubgroup(0, "Иванов Иван", Subgroup.NONE)
        assertEquals(Subgroup.NONE, cleared.subgroupOf(0, "Иванов Иван"))
        assertFalse(cleared.studentSubgroups.containsKey("0:Иванов Иван"))
        // NONE-студент виден при любом фильтре (общий поток).
        assertTrue(cleared.matchesFilter(0, "Иванов Иван", SubgroupMode.GROUP_A))
        assertTrue(cleared.matchesFilter(0, "Иванов Иван", SubgroupMode.GROUP_B))
    }

    @Test
    fun `stats default filter keeps legacy behaviour of recording everyone`() {
        val date = "2026-11-30"
        val config = sampleConfig()
        val record = DailyAttendanceRecord(
            date = date,
            studentMarks = mapOf(
                ScheduleCalculator.studentKey(1, "Сидоров Пётр") to StudentDayMark(listOf(false, false, false), "НЕУВ")
            )
        )
        val result = StatsCalculator.applySessionToStats(config, date, record)
        assertTrue(result.applied)
        assertEquals(listOf(0, 0, 3, 0), result.stats.s["2"])
        assertEquals(listOf(3, 0, 0, 0), result.stats.s["3"])
    }

    @Test
    fun `class mode selection updates only the targeted pair`() {
        val config = sampleConfig()
            .withClassMode(2, "MONDAY", 0, SubgroupMode.GROUP_A)
            .withClassMode(2, "MONDAY", 2, SubgroupMode.GROUP_B)
        assertEquals(SubgroupMode.GROUP_A, config.classModeAt(2, "MONDAY", 0))
        assertEquals(SubgroupMode.ALL, config.classModeAt(2, "MONDAY", 1))
        assertEquals(SubgroupMode.GROUP_B, config.classModeAt(2, "MONDAY", 2))
        // Неделя, которой нет в расписании, не создаёт запись.
        assertEquals(SubgroupMode.ALL, config.classModeAt(1, "MONDAY", 0))
    }

    @Test
    fun `stats object survives legacy config normalization`() {
        val legacy = JournalConfig(
            groupName = "Старая",
            subgroups = listOf(SubgroupConfig("А", listOf("Иванов Иван"))),
            stats = JournalStats(v = 1, n = 7, last = "2026-11-10", s = mapOf("0" to listOf(6, 1, 0)))
        ).normalized()
        assertEquals(7, legacy.stats?.n)
        assertEquals(listOf(6, 1, 0, 0), legacy.stats?.s?.get("0"))
    }
}
