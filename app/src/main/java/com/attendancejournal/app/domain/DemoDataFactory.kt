package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.ExportFormatConfig
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.Subgroup
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.WeekSchedule
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

object DemoDataFactory {

    fun currentWeekMonday(today: LocalDate = LocalDate.now()): String =
        today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).toString()

    fun createEmptyTemplate(today: LocalDate = LocalDate.now()): JournalConfig =
        JournalConfig(
            groupName = "Моя группа",
            referenceMonday = currentWeekMonday(today),
            cycleLength = 2,
            referenceWeekNumber = 1,
            presentSymbol = "+",
            absentSymbol = "-",
            reasons = listOf("НЕУВ", "УВ", "ОСВ"),
            holidays = listOf("2026-12-31"),
            validUntil = "2026-12-31",
            subgroups = listOf(
                SubgroupConfig(name = "ПОДГРУППА А", students = emptyList())
            ),
            exportFormat = ExportFormatConfig()
        ).normalized()

    fun createDemoConfig(today: LocalDate = LocalDate.now()): JournalConfig =
        JournalConfig(
            groupName = "ИВТ-21",
            referenceMonday = currentWeekMonday(today),
            cycleLength = 2,
            referenceWeekNumber = 1,
            presentSymbol = "+",
            absentSymbol = "-",
            reasons = listOf("НЕУВ", "УВ", "ОСВ"),
            holidays = listOf("2026-12-31"),
            validUntil = "2026-12-31",
            subgroups = listOf(
                SubgroupConfig(
                    name = "ПОДГРУППА А",
                    students = listOf(
                        "Абрамов Алексей",
                        "Белова Ксения",
                        "Воронов Дмитрий",
                        "Громова Елена",
                        "Давыдов Максим"
                    )
                ),
                SubgroupConfig(
                    name = "ПОДГРУППА Б",
                    students = listOf(
                        "Егоров Никита",
                        "Жукова Анна",
                        "Зайцев Илья",
                        "Ильина Татьяна",
                        "Козлов Сергей"
                    )
                )
            ),
            schedule = listOf(
                WeekSchedule(
                    weekNumber = 1,
                    days = mapOf(
                        "MONDAY" to listOf("9:40 Математический анализ", "11:20 Программирование", "13:00 Английский язык"),
                        "TUESDAY" to listOf("9:40 Физика", "11:20 Алгоритмы"),
                        "WEDNESDAY" to listOf("8:00 Дискретная математика", "9:40 Базы данных", "13:00 Физкультура"),
                        "THURSDAY" to listOf("9:40 Операционные системы", "11:20 Программирование"),
                        "FRIDAY" to listOf("9:40 Философия", "11:20 Математический анализ"),
                        "SATURDAY" to emptyList()
                    )
                ),
                WeekSchedule(
                    weekNumber = 2,
                    days = mapOf(
                        "MONDAY" to listOf("9:40 Математический анализ", "11:20 Базы данных", "13:00 История"),
                        "TUESDAY" to listOf("9:40 Алгоритмы", "11:20 Компьютерные сети"),
                        "WEDNESDAY" to listOf("9:40 Дискретная математика", "13:00 Физкультура"),
                        "THURSDAY" to listOf("9:40 Операционные системы", "11:20 Веб-технологии"),
                        "FRIDAY" to listOf("9:40 Английский язык", "11:20 Программирование"),
                        "SATURDAY" to listOf("9:40 Проектный практикум")
                    )
                )
            ),
            studentSubgroups = mapOf(
                "0:Абрамов Алексей" to Subgroup.GROUP_A,
                "0:Белова Ксения" to Subgroup.GROUP_A,
                "0:Воронов Дмитрий" to Subgroup.GROUP_A,
                "0:Громова Елена" to Subgroup.GROUP_A,
                "0:Давыдов Максим" to Subgroup.GROUP_A,
                "1:Егоров Никита" to Subgroup.GROUP_B,
                "1:Жукова Анна" to Subgroup.GROUP_B,
                "1:Зайцев Илья" to Subgroup.GROUP_B,
                "1:Ильина Татьяна" to Subgroup.GROUP_B,
                "1:Козлов Сергей" to Subgroup.GROUP_B
            ),
            exportFormat = ExportFormatConfig()
        ).normalized()
}
