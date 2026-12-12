package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.SubgroupMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

class AutoCommitTest {

    private fun config(): JournalConfig = JournalConfig(
        groupName = "Тест",
        referenceMonday = "2026-11-02",
        subgroups = listOf(SubgroupConfig("А", listOf("Иванов Иван", "Петрова Анна"))),
        schedule = listOf(
            com.attendancejournal.app.data.model.WeekSchedule(
                weekNumber = 1,
                days = mapOf("MONDAY" to listOf("Пара 1", "Пара 2", "Пара 3"))
            )
        )
    ).normalized()

    private fun record(date: String): DailyAttendanceRecord = DailyAttendanceRecord(
        date = date,
        customClasses = listOf("Пара 1", "Пара 2", "Пара 3"),
        studentMarks = mapOf(
            "0:Иванов Иван" to StudentDayMark(listOf(false, false, true), "НЕУВ"),
            "0:Петрова Анна" to StudentDayMark(listOf(true, true, true), null)
        )
    )

    @Test
    fun `committing the same day twice is idempotent`() {
        val config = config()
        val rec = record("2026-11-02")

        val first = StatsCalculator.applySessionToStats(config, rec.date, rec, SubgroupMode.ALL)
        assertTrue(first.applied)
        assertEquals(3, first.stats.n)
        assertEquals(listOf(1, 0, 2, 0), first.stats.s["0"])
        assertTrue(first.stats.committed.contains("2026-11-02"))

        val afterFirst = config.copy(stats = first.stats)
        val second = StatsCalculator.applySessionToStats(afterFirst, rec.date, rec, SubgroupMode.ALL)
        assertFalse(second.applied)
        assertEquals(3, second.stats.n)
        assertEquals(listOf(1, 0, 2, 0), second.stats.s["0"])
    }

    @Test
    fun `catch-up selects past uncommitted days and today only after cutoff`() {
        val records = listOf(
            DailyAttendanceRecord("2026-11-01"),
            DailyAttendanceRecord("2026-11-02"),
            DailyAttendanceRecord("2026-11-03")
        )
        val today = LocalDate.of(2026, 11, 3)

        val before23 = AutoCommitPlanner.datesToCommit(
            records, listOf("2026-11-01"), today, LocalTime.of(22, 0)
        )
        assertEquals(listOf("2026-11-02"), before23)

        val after23 = AutoCommitPlanner.datesToCommit(
            records, listOf("2026-11-01"), today, LocalTime.of(23, 5)
        )
        assertEquals(listOf("2026-11-02", "2026-11-03"), after23)

        val allCommitted = AutoCommitPlanner.datesToCommit(
            records, listOf("2026-11-01", "2026-11-02", "2026-11-03"), today, LocalTime.of(23, 30)
        )
        assertTrue(allCommitted.isEmpty())
    }

    @Test
    fun `catch-up commits each missed day exactly once`() {
        var cfg = config()
        val records = listOf(record("2026-11-01"), record("2026-11-02"))
        val toCommit = AutoCommitPlanner.datesToCommit(
            records, cfg.stats?.committed.orEmpty(), LocalDate.of(2026, 11, 3), LocalTime.of(9, 0)
        )
        assertEquals(listOf("2026-11-01", "2026-11-02"), toCommit)
        for (d in toCommit) {
            val rec = records.first { it.date == d }
            val res = StatsCalculator.applySessionToStats(cfg, d, rec, SubgroupMode.ALL)
            assertTrue(res.applied)
            cfg = cfg.copy(stats = res.stats)
        }
        assertEquals(6, cfg.stats?.n)
        assertEquals(2, cfg.stats?.committed?.size)

        // Повторный догоняющий прогон ничего не добавляет.
        val again = AutoCommitPlanner.datesToCommit(
            records, cfg.stats?.committed.orEmpty(), LocalDate.of(2026, 11, 3), LocalTime.of(9, 0)
        )
        assertTrue(again.isEmpty())
    }
}