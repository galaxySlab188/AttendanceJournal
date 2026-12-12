package com.attendancejournal.app.domain

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.SubgroupMode
import java.time.LocalDate
import java.time.temporal.ChronoUnit

object ScheduleCalculator {

    /** Статус отметки по одной паре. */
    enum class ClassStatus { PRESENT, LATE, ABSENT }

    fun statusOf(mark: StudentDayMark?, index: Int): ClassStatus {
        val present = mark?.marks?.getOrNull(index) ?: true
        if (!present) return ClassStatus.ABSENT
        val late = mark?.late?.getOrNull(index) ?: false
        return if (late) ClassStatus.LATE else ClassStatus.PRESENT
    }

    fun parseDateOrNull(isoDate: String): LocalDate? =
        runCatching { LocalDate.parse(isoDate.trim()) }.getOrNull()

    fun parseDateOrDefault(isoDate: String, fallback: LocalDate = LocalDate.now()): LocalDate =
        parseDateOrNull(isoDate) ?: fallback

    fun calculateWeekNumber(
        date: LocalDate,
        referenceMonday: LocalDate,
        referenceWeekNumber: Int,
        cycleLength: Int
    ): Int {
        val safeCycle = cycleLength.coerceAtLeast(1)
        val safeRefWeek = referenceWeekNumber.coerceIn(1, safeCycle)
        val daysFromRef = ChronoUnit.DAYS.between(referenceMonday, date)
        val weeksOffset = Math.floorDiv(daysFromRef, 7L)
        val zeroBasedWeek = Math.floorMod(weeksOffset + (safeRefWeek - 1).toLong(), safeCycle.toLong()).toInt()
        return zeroBasedWeek + 1
    }

    fun calculateWeekNumber(date: LocalDate, config: JournalConfig): Int {
        val refDate = parseDateOrDefault(config.referenceMonday, date)
        return calculateWeekNumber(
            date = date,
            referenceMonday = refDate,
            referenceWeekNumber = config.referenceWeekNumber,
            cycleLength = config.cycleLength
        )
    }

    fun isHoliday(config: JournalConfig, date: LocalDate): Boolean {
        val target = date.toString()
        return config.holidays.any { it.trim() == target }
    }

    fun scheduledClassesForDay(
        config: JournalConfig,
        date: LocalDate,
        weekNumber: Int
    ): List<String> {
        if (isHoliday(config, date)) return emptyList()
        val weekSchedule = config.schedule.firstOrNull { it.weekNumber == weekNumber }
        return weekSchedule?.days?.get(date.dayOfWeek.name).orEmpty()
    }

    fun allUniqueClasses(config: JournalConfig): List<String> {
        val unique = linkedSetOf<String>()
        config.schedule.forEach { week ->
            JournalConfig.WORK_DAYS.forEach { day ->
                week.days[day.name].orEmpty().forEach { item ->
                    val trimmed = item.trim()
                    if (trimmed.isNotEmpty()) unique += trimmed
                }
            }
        }
        return unique.toList()
    }

    fun effectiveClassesForDay(
        config: JournalConfig,
        date: LocalDate,
        record: DailyAttendanceRecord
    ): EffectiveDaySchedule {
        val autoWeek = calculateWeekNumber(date, config)
        val activeWeek = record.weekOverride?.coerceIn(1, config.cycleLength.coerceAtLeast(1)) ?: autoWeek
        val holiday = isHoliday(config, date)
        val scheduled = scheduledClassesForDay(config, date, activeWeek)
        val displayClasses = when {
            record.customClasses != null -> record.customClasses
            record.classCountOverride != null -> {
                val targetCount = record.classCountOverride.coerceAtLeast(0)
                List(targetCount) { index ->
                    scheduled.getOrNull(index) ?: "Пара ${index + 1} (доп.)"
                }
            }
            else -> scheduled
        }
        val scheduledModes = config.classModesForDay(activeWeek, date.dayOfWeek.name)
        val displayModes = List(displayClasses.size) { index ->
            scheduledModes.getOrNull(index) ?: SubgroupMode.ALL
        }
        return EffectiveDaySchedule(
            autoWeekNumber = autoWeek,
            activeWeekNumber = activeWeek,
            isWeekOverridden = record.weekOverride != null && record.weekOverride != autoWeek,
            isHoliday = holiday,
            isCustomEdited = record.customClasses != null || record.classCountOverride != null,
            scheduledCount = scheduled.size,
            classes = displayClasses,
            classModes = displayModes
        )
    }

    fun studentKey(subgroupIndex: Int, studentName: String): String =
        "$subgroupIndex:$studentName"

    fun resolveStudentMark(
        record: DailyAttendanceRecord,
        subgroupIndex: Int,
        studentName: String,
        classCount: Int
    ): StudentDayMark {
        val key = studentKey(subgroupIndex, studentName)
        return adjustMarksForCount(
            current = record.studentMarks[key],
            targetCount = classCount
        )
    }

    private fun alignedLate(current: StudentDayMark?, targetCount: Int): List<Boolean> {
        val existing = current?.late.orEmpty()
        return if (existing.size >= targetCount) {
            existing.take(targetCount)
        } else {
            existing + List(targetCount - existing.size) { false }
        }
    }

    fun adjustMarksForCount(
        current: StudentDayMark?,
        targetCount: Int
    ): StudentDayMark {
        if (targetCount <= 0) {
            return StudentDayMark(marks = emptyList(), reason = null, late = emptyList())
        }
        val currentMarks = current?.marks.orEmpty()
        val adjusted = if (currentMarks.size >= targetCount) {
            currentMarks.take(targetCount)
        } else {
            currentMarks + List(targetCount - currentMarks.size) { true }
        }
        val late = alignedLate(current, targetCount)
        val reason = if (adjusted.all { it } && late.none { it }) null else current?.reason
        return StudentDayMark(marks = adjusted, reason = reason, late = late)
    }

    fun removeClassMarkAt(
        current: StudentDayMark?,
        removeIndex: Int,
        previousCount: Int
    ): StudentDayMark {
        if (previousCount <= 0 || removeIndex !in 0 until previousCount) {
            return adjustMarksForCount(current, (previousCount - 1).coerceAtLeast(0))
        }
        val normalized = adjustMarksForCount(current, previousCount)
        val nextMarks = normalized.marks.toMutableList().apply { removeAt(removeIndex) }
        val nextLate = normalized.late.toMutableList().apply { removeAt(removeIndex) }
        val nextReason = if (nextMarks.all { it } && nextLate.none { it }) null else normalized.reason
        return StudentDayMark(marks = nextMarks, reason = nextReason, late = nextLate)
    }

    fun swapClassMarks(
        current: StudentDayMark?,
        fromIndex: Int,
        toIndex: Int,
        classCount: Int
    ): StudentDayMark {
        if (classCount <= 1 || fromIndex !in 0 until classCount || toIndex !in 0 until classCount || fromIndex == toIndex) {
            return adjustMarksForCount(current, classCount)
        }
        val normalized = adjustMarksForCount(current, classCount)
        val nextMarks = normalized.marks.toMutableList().apply {
            val tmp = this[fromIndex]; this[fromIndex] = this[toIndex]; this[toIndex] = tmp
        }
        val nextLate = normalized.late.toMutableList().apply {
            val tmp = this[fromIndex]; this[fromIndex] = this[toIndex]; this[toIndex] = tmp
        }
        return StudentDayMark(marks = nextMarks, reason = normalized.reason, late = nextLate)
    }

    fun addClassMarkAtEnd(
        current: StudentDayMark?,
        previousCount: Int
    ): StudentDayMark {
        val normalized = adjustMarksForCount(current, previousCount)
        val nextMarks = normalized.marks + true
        val nextLate = normalized.late + false
        val nextReason = if (nextMarks.all { it } && nextLate.none { it }) null else normalized.reason
        return StudentDayMark(marks = nextMarks, reason = nextReason, late = nextLate)
    }

    fun toggleWholeDay(
        current: StudentDayMark?,
        classCount: Int,
        defaultReason: String?
    ): StudentDayMark {
        if (classCount <= 0) return StudentDayMark()
        val normalized = adjustMarksForCount(current, classCount)
        val allPresent = normalized.marks.all { it }
        return if (allPresent && normalized.late.none { it }) {
            StudentDayMark(
                marks = List(classCount) { false },
                reason = normalized.reason ?: defaultReason,
                late = List(classCount) { false }
            )
        } else {
            StudentDayMark(
                marks = List(classCount) { true },
                reason = null,
                late = List(classCount) { false }
            )
        }
    }

    fun toggleSingleClass(
        current: StudentDayMark?,
        classIndex: Int,
        classCount: Int,
        defaultReason: String?
    ): StudentDayMark {
        if (classCount <= 0 || classIndex !in 0 until classCount) return StudentDayMark()
        val normalized = adjustMarksForCount(current, classCount)
        val wasAllPresent = normalized.marks.all { it } && normalized.late.none { it }
        val updatedMarks = normalized.marks.toMutableList().apply { this[classIndex] = !this[classIndex] }
        val updatedLate = normalized.late.toMutableList().apply { this[classIndex] = false }
        val isNowAllPresent = updatedMarks.all { it } && updatedLate.none { it }
        val nextReason = when {
            isNowAllPresent -> null
            wasAllPresent -> defaultReason
            else -> normalized.reason
        }
        return StudentDayMark(marks = updatedMarks, reason = nextReason, late = updatedLate)
    }

    /**
     * Циклическое переключение статуса пары: Присутствовал (+) → Опоздал (ОП) → Отсутствовал (−) → Присутствовал.
     */
    fun cycleClassStatus(
        current: StudentDayMark?,
        classIndex: Int,
        classCount: Int,
        defaultReason: String?
    ): StudentDayMark {
        if (classCount <= 0 || classIndex !in 0 until classCount) return StudentDayMark()
        val normalized = adjustMarksForCount(current, classCount)
        val wasAllPresent = normalized.marks.all { it } && normalized.late.none { it }
        val nextStatus = when (statusOf(normalized, classIndex)) {
            ClassStatus.PRESENT -> ClassStatus.LATE
            ClassStatus.LATE -> ClassStatus.ABSENT
            ClassStatus.ABSENT -> ClassStatus.PRESENT
        }
        val updatedMarks = normalized.marks.toMutableList()
        val updatedLate = normalized.late.toMutableList()
        when (nextStatus) {
            ClassStatus.PRESENT -> { updatedMarks[classIndex] = true; updatedLate[classIndex] = false }
            ClassStatus.LATE -> { updatedMarks[classIndex] = true; updatedLate[classIndex] = true }
            ClassStatus.ABSENT -> { updatedMarks[classIndex] = false; updatedLate[classIndex] = false }
        }
        val isNowAllPresent = updatedMarks.all { it } && updatedLate.none { it }
        val nextReason = when {
            isNowAllPresent -> null
            wasAllPresent -> defaultReason
            else -> normalized.reason
        }
        return StudentDayMark(marks = updatedMarks, reason = nextReason, late = updatedLate)
    }

    fun cycleReason(
        current: StudentDayMark?,
        classCount: Int,
        reasons: List<String>
    ): StudentDayMark {
        val normalized = adjustMarksForCount(current, classCount)
        if (normalized.marks.all { it }) {
            return normalized.copy(reason = null)
        }
        if (reasons.isEmpty()) {
            return normalized.copy(reason = null)
        }
        val currentIdx = reasons.indexOf(normalized.reason)
        val nextReason = when {
            currentIdx == -1 -> reasons.first()
            currentIdx == reasons.lastIndex -> null
            else -> reasons[currentIdx + 1]
        }
        return normalized.copy(reason = nextReason)
    }
}

data class EffectiveDaySchedule(
    val autoWeekNumber: Int,
    val activeWeekNumber: Int,
    val isWeekOverridden: Boolean,
    val isHoliday: Boolean,
    val isCustomEdited: Boolean,
    val scheduledCount: Int,
    val classes: List<String>,
    val classModes: List<SubgroupMode> = emptyList()
)