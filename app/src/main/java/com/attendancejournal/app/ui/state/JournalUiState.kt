package com.attendancejournal.app.ui.state

import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.ExportMode
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.PersonalConfigOverlay
import com.attendancejournal.app.data.model.Subgroup
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.data.storage.ConfigLoadOutcome
import com.attendancejournal.app.data.storage.JournalRepository
import com.attendancejournal.app.domain.ApplyStatsResult
import com.attendancejournal.app.domain.DemoDataFactory
import com.attendancejournal.app.domain.EffectiveDaySchedule
import com.attendancejournal.app.domain.JournalFormatter
import com.attendancejournal.app.domain.ScheduleCalculator
import com.attendancejournal.app.domain.StatsCalculator
import com.attendancejournal.app.domain.excel.ExcelReportBuilder
import com.attendancejournal.app.domain.excel.ExcelReportDataset
import com.attendancejournal.app.domain.excel.ExcelSanitizer
import com.attendancejournal.app.domain.excel.ImportedXlsx
import java.time.LocalDate

enum class AppScreen {
    ONBOARDING,
    ATTENDANCE,
    SETTINGS
}

class JournalController(private val repository: JournalRepository) {

    val isPersonal: Boolean = repository.isPersonalMode()

    private val initialOutcome: ConfigLoadOutcome = repository.loadConfigOutcome()

    var config by mutableStateOf(
        when (initialOutcome) {
            is ConfigLoadOutcome.Loaded -> initialOutcome.config
            is ConfigLoadOutcome.Corrupted -> DemoDataFactory.createEmptyTemplate()
            is ConfigLoadOutcome.PersonalPresetError -> DemoDataFactory.createEmptyTemplate()
        }
    )
        private set

    var configLoadError by mutableStateOf<String?>(
        when (initialOutcome) {
            is ConfigLoadOutcome.Loaded -> null
            is ConfigLoadOutcome.Corrupted -> buildString {
                append(initialOutcome.message)
                if (initialOutcome.backupFileName != null) {
                    append(" Резервная копия: ${initialOutcome.backupFileName}.")
                }
                append(" Импортируйте рабочий JSON или сбросьте шаблон вручную.")
            }
            is ConfigLoadOutcome.PersonalPresetError -> initialOutcome.message
        }
    )
        private set

    var selectedDate by mutableStateOf(LocalDate.now())
        private set

    private val initialAttendance = repository.loadAttendanceOutcome(LocalDate.now())

    var record by mutableStateOf(initialAttendance.record)
        private set

    var attendanceWarning by mutableStateOf(initialAttendance.warningMessage)
        private set

    var exportMode by mutableStateOf(ExportMode.FULL)
        private set

    /**
     * Активный фильтр подгрупп на экране журнала. По умолчанию общий поток;
     * при открытии дня и выборе пары автоматически подтягивает режим этой пары,
     * но староста может переключить вручную.
     */
    var subgroupFilter by mutableStateOf(SubgroupMode.ALL)
        private set

    var personalIncludeDate by mutableStateOf(
        if (isPersonal) {
            repository.loadPersonalIncludeDate() ?: config.exportFormat.includeDate
        } else {
            config.exportFormat.includeDate
        }
    )
        private set

    var useDynamicColor by mutableStateOf(repository.loadUseDynamicColor())
        private set

    /** Одноразовое предупреждение для UI (например, Material You недоступен на этой версии Android). */
    var userWarning by mutableStateOf<String?>(null)
        private set

    var autoCommitEnabled by mutableStateOf(repository.isAutoCommitEnabled())
        private set

    var lastAutoCommitAt by mutableStateOf(repository.lastAutoCommitAt())
        private set

    var currentScreen by mutableStateOf(
        if (!isPersonal && initialOutcome is ConfigLoadOutcome.Loaded && initialOutcome.isFirstRun) {
            AppScreen.ONBOARDING
        } else {
            AppScreen.ATTENDANCE
        }
    )
        private set

    init {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S && useDynamicColor) {
            useDynamicColor = false
            repository.saveUseDynamicColor(false)
        }
        subgroupFilter = autoFilterForDay()
        // Догоняющий зачёт при каждом запуске: фиксируем незачтённые прошедшие дни
        // и сегодняшний после 23:00. Ошибки не должны блокировать старт приложения.
        runCatching {
            val applied = repository.runAutoCommitCatchUp()
            if (applied.isNotEmpty()) {
                val outcome = repository.loadConfigOutcome()
                if (outcome is ConfigLoadOutcome.Loaded) config = outcome.config
            }
            lastAutoCommitAt = repository.lastAutoCommitAt()
        }
        runCatching {
            if (autoCommitEnabled) repository.scheduleAutoCommit()
        }
    }

    val daySchedule: EffectiveDaySchedule
        get() = ScheduleCalculator.effectiveClassesForDay(config, selectedDate, record)

    private fun autoFilterForDay(): SubgroupMode =
        daySchedule.classModes.firstOrNull { it != SubgroupMode.ALL } ?: SubgroupMode.ALL

    fun dismissAttendanceWarning() {
        attendanceWarning = null
    }

    fun resolveCorruptedConfigWithEmptyTemplate() {
        if (isPersonal) return
        val empty = DemoDataFactory.createEmptyTemplate()
        repository.saveConfig(empty)
        config = empty
        configLoadError = null
        currentScreen = AppScreen.SETTINGS
    }

    fun selectDate(date: LocalDate) {
        selectedDate = date
        val outcome = repository.loadAttendanceOutcome(date)
        record = outcome.record
        attendanceWarning = outcome.warningMessage
        subgroupFilter = autoFilterForDay()
    }

    fun stepDate(days: Long) {
        selectDate(selectedDate.plusDays(days))
    }

    fun applySubgroupFilter(mode: SubgroupMode) {
        subgroupFilter = mode
    }

    /** Выбор пары в расписании подтягивает её режим подгрупп в переключатель. */
    fun selectClassFilter(classIndex: Int) {
        val modes = daySchedule.classModes
        if (classIndex in modes.indices) {
            subgroupFilter = modes[classIndex]
        }
    }

    fun setSelectedDayClassMode(classIndex: Int, mode: SubgroupMode) {
        val activeWeek = daySchedule.activeWeekNumber
        val dayKey = selectedDate.dayOfWeek.name
        persistConfigChange(config.withClassMode(activeWeek, dayKey, classIndex, mode))
        subgroupFilter = mode
    }

    fun setStudentSubgroup(subgroupIndex: Int, studentName: String, subgroup: Subgroup) {
        persistConfigChange(config.withStudentSubgroup(subgroupIndex, studentName, subgroup))
    }

    fun cycleStudentSubgroup(subgroupIndex: Int, studentName: String) {
        val next = when (config.subgroupOf(subgroupIndex, studentName)) {
            Subgroup.NONE -> Subgroup.GROUP_A
            Subgroup.GROUP_A -> Subgroup.GROUP_B
            Subgroup.GROUP_B -> Subgroup.NONE
        }
        setStudentSubgroup(subgroupIndex, studentName, next)
    }

    fun setWeekOverride(weekNumber: Int?) {
        val currentSchedule = daySchedule
        val updatedOverride = if (weekNumber == null || weekNumber == currentSchedule.autoWeekNumber) {
            null
        } else {
            weekNumber.coerceIn(1, config.cycleLength.coerceAtLeast(1))
        }
        val provisionalRecord = record.copy(weekOverride = updatedOverride)
        val nextCount = ScheduleCalculator.effectiveClassesForDay(config, selectedDate, provisionalRecord).classes.size
        val adjustedMarks = adjustAllExistingMarks(provisionalRecord, nextCount)
        saveAndApplyRecord(provisionalRecord.copy(studentMarks = adjustedMarks))
    }

    fun addDayClass(className: String) {
        val trimmed = className.trim()
        if (trimmed.isEmpty()) return
        val currentClasses = daySchedule.classes
        if (currentClasses.size >= 12) return
        val previousCount = currentClasses.size
        val nextClasses = currentClasses + trimmed
        val updatedMarks = record.studentMarks.mapValues { (_, mark) ->
            ScheduleCalculator.addClassMarkAtEnd(mark, previousCount)
        }
        saveAndApplyRecord(
            record.copy(
                classCountOverride = null,
                customClasses = nextClasses,
                studentMarks = updatedMarks
            )
        )
    }

    fun updateDayClass(index: Int, className: String) {
        val trimmed = className.trim()
        if (trimmed.isEmpty()) return
        val currentClasses = daySchedule.classes
        if (index !in currentClasses.indices) return
        val nextClasses = currentClasses.toMutableList().apply {
            this[index] = trimmed
        }
        saveAndApplyRecord(
            record.copy(
                classCountOverride = null,
                customClasses = nextClasses
            )
        )
    }

    fun removeDayClass(index: Int) {
        val currentClasses = daySchedule.classes
        if (index !in currentClasses.indices) return
        val previousCount = currentClasses.size
        val nextClasses = currentClasses.toMutableList().apply {
            removeAt(index)
        }
        val updatedMarks = record.studentMarks.mapValues { (_, mark) ->
            ScheduleCalculator.removeClassMarkAt(mark, index, previousCount)
        }
        saveAndApplyRecord(
            record.copy(
                classCountOverride = null,
                customClasses = nextClasses,
                studentMarks = updatedMarks
            )
        )
    }

    fun moveDayClass(index: Int, direction: Int) {
        val currentClasses = daySchedule.classes
        val targetIndex = index + direction
        if (index !in currentClasses.indices || targetIndex !in currentClasses.indices) return
        val count = currentClasses.size
        val nextClasses = currentClasses.toMutableList().apply {
            val tmp = this[index]
            this[index] = this[targetIndex]
            this[targetIndex] = tmp
        }
        val updatedMarks = record.studentMarks.mapValues { (_, mark) ->
            ScheduleCalculator.swapClassMarks(mark, index, targetIndex, count)
        }
        saveAndApplyRecord(
            record.copy(
                classCountOverride = null,
                customClasses = nextClasses,
                studentMarks = updatedMarks
            )
        )
    }

    fun resetDayClassesToSchedule() {
        val provisionalRecord = record.copy(
            classCountOverride = null,
            customClasses = null
        )
        val nextCount = ScheduleCalculator.effectiveClassesForDay(config, selectedDate, provisionalRecord).classes.size
        val adjustedMarks = adjustAllExistingMarks(provisionalRecord, nextCount)
        saveAndApplyRecord(provisionalRecord.copy(studentMarks = adjustedMarks))
    }

    private fun relevantIndicesFor(subgroupIndex: Int, studentName: String): List<Int> {
        val schedule = daySchedule
        return ScheduleCalculator.relevantClassIndices(
            classModes = schedule.classModes,
            classCount = schedule.classes.size,
            subgroup = config.subgroupOf(subgroupIndex, studentName)
        )
    }

    fun toggleStudentWholeDay(subgroupIndex: Int, studentName: String) {
        val classCount = daySchedule.classes.size
        if (classCount <= 0) return
        val key = ScheduleCalculator.studentKey(subgroupIndex, studentName)
        val nextMark = ScheduleCalculator.toggleWholeDay(
            current = record.studentMarks[key],
            classCount = classCount,
            defaultReason = config.reasons.firstOrNull(),
            indices = relevantIndicesFor(subgroupIndex, studentName)
        )
        updateStudentMark(key, nextMark)
    }

    fun toggleStudentClass(subgroupIndex: Int, studentName: String, classIndex: Int) {
        val classCount = daySchedule.classes.size
        if (classCount <= 0) return
        val key = ScheduleCalculator.studentKey(subgroupIndex, studentName)
        val nextMark = ScheduleCalculator.toggleSingleClass(
            current = record.studentMarks[key],
            classIndex = classIndex,
            classCount = classCount,
            defaultReason = config.reasons.firstOrNull(),
            indices = relevantIndicesFor(subgroupIndex, studentName)
        )
        updateStudentMark(key, nextMark)
    }

    /** Цикл статуса пары: Присутствовал (+) → Опоздал (ОП) → Отсутствовал (−) → Присутствовал. */
    fun cycleStudentClassStatus(subgroupIndex: Int, studentName: String, classIndex: Int) {
        val classCount = daySchedule.classes.size
        if (classCount <= 0) return
        val key = ScheduleCalculator.studentKey(subgroupIndex, studentName)
        val nextMark = ScheduleCalculator.cycleClassStatus(
            current = record.studentMarks[key],
            classIndex = classIndex,
            classCount = classCount,
            defaultReason = config.reasons.firstOrNull(),
            indices = relevantIndicesFor(subgroupIndex, studentName)
        )
        updateStudentMark(key, nextMark)
    }

    fun cycleStudentReason(subgroupIndex: Int, studentName: String) {
        val classCount = daySchedule.classes.size
        val key = ScheduleCalculator.studentKey(subgroupIndex, studentName)
        val nextMark = ScheduleCalculator.cycleReason(
            current = record.studentMarks[key],
            classCount = classCount,
            reasons = config.reasons,
            indices = relevantIndicesFor(subgroupIndex, studentName)
        )
        updateStudentMark(key, nextMark)
    }

    fun setExportModeValue(mode: ExportMode) {
        exportMode = mode
    }

    fun setPersonalIncludeDateValue(includeDate: Boolean) {
        personalIncludeDate = includeDate
        if (isPersonal) {
            repository.savePersonalIncludeDate(includeDate)
        }
    }

    fun setUseDynamicColorValue(enabled: Boolean) {
        // Material You доступен только на Android 12+ (API 31). На более старых
        // версиях честно сообщаем об ограничении, переключатель не включаем,
        // а приложение продолжает работу с фирменной темой.
        if (enabled && android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.S) {
            userWarning = "Ваша версия Android не поддерживает Material You (нужен Android 12 и выше). Оставлена фирменная тема — приложение работает как прежде."
            return
        }
        useDynamicColor = enabled
        repository.saveUseDynamicColor(enabled)
    }

    fun dismissUserWarning() {
        userWarning = null
    }

    fun buildFormattedJournal(): String {
        val effectiveConfig = if (isPersonal) {
            config.copy(
                exportFormat = config.exportFormat.copy(includeDate = personalIncludeDate)
            )
        } else {
            config
        }
        return JournalFormatter.format(
            config = effectiveConfig,
            date = selectedDate,
            record = record,
            exportMode = exportMode,
            filter = subgroupFilter
        )
    }

    fun finishOnboardingWithDemo() {
        if (isPersonal) return
        val demo = DemoDataFactory.createDemoConfig()
        repository.saveConfig(demo)
        config = demo
        configLoadError = null
        currentScreen = AppScreen.ATTENDANCE
    }

    fun finishOnboardingWithEmpty(openSettingsImmediately: Boolean) {
        if (isPersonal) return
        val empty = DemoDataFactory.createEmptyTemplate()
        repository.saveConfig(empty)
        config = empty
        configLoadError = null
        currentScreen = if (openSettingsImmediately) AppScreen.SETTINGS else AppScreen.ATTENDANCE
    }

    fun openSettings() {
        if (isPersonal) return
        currentScreen = AppScreen.SETTINGS
    }

    fun closeSettings() {
        currentScreen = AppScreen.ATTENDANCE
    }

    fun saveUpdatedConfig(newConfig: JournalConfig) {
        if (isPersonal) return
        val normalized = newConfig.normalized()
        repository.saveConfig(normalized)
        config = normalized
        configLoadError = null
        val nextCount = daySchedule.classes.size
        val adjustedMarks = adjustAllExistingMarks(record, nextCount)
        if (adjustedMarks != record.studentMarks) {
            saveAndApplyRecord(record.copy(studentMarks = adjustedMarks))
        }
    }

    private fun persistConfigChange(updated: JournalConfig) {
        val normalized = updated.normalized()
        config = normalized
        if (isPersonal) {
            repository.savePersonalOverlay(
                PersonalConfigOverlay(
                    studentSubgroups = normalized.studentSubgroups,
                    scheduleClassModes = normalized.schedule.associate { it.weekNumber.toString() to it.classModes }
                )
            )
        } else {
            repository.saveConfig(normalized)
        }
    }

    fun exportConfig(uri: Uri, targetConfig: JournalConfig): Result<Unit> =
        repository.exportConfigToUri(uri, targetConfig)

    fun buildExcelDataset(): ExcelReportDataset =
        ExcelReportBuilder.fromDayRecord(
            config = config,
            date = selectedDate,
            record = record,
            filter = subgroupFilter
        )

    fun suggestExcelFileName(): String {
        val slug = ExcelSanitizer.safeFileSlug(config.groupName)
        return "attendance_${slug}_$selectedDate.xlsx"
    }

    fun exportExcel(uri: Uri): Result<Unit> =
        repository.exportExcelToUri(uri, buildExcelDataset())

    fun createShareableExcelUri(): Result<Uri> =
        repository.createShareableExcelFile(buildExcelDataset(), selectedDate.toString())

    fun recordSelectedDayIntoStats(): ApplyStatsResult {
        val res = StatsCalculator.applySessionToStats(
            config = config,
            sessionDateIso = selectedDate.toString(),
            record = record,
            filter = subgroupFilter
        )
        if (res.applied) {
            config = repository.persistStats(res.stats, config)
        }
        return res
    }

    fun resetCumulativeStats() {
        val clean = StatsCalculator.resetStats(config)
        config = repository.persistStats(clean, config)
    }

    fun setAutoCommitEnabledValue(enabled: Boolean) {
        autoCommitEnabled = enabled
        repository.setAutoCommitEnabled(enabled)
        if (enabled) repository.scheduleAutoCommit() else repository.cancelAutoCommit()
    }

    fun refreshAutoCommitIndicator() {
        lastAutoCommitAt = repository.lastAutoCommitAt()
    }

    fun multiDayExportFileName(): String {
        val slug = ExcelSanitizer.safeFileSlug(config.groupName)
        return "attendance_all_${slug}_${selectedDate}.xlsx"
    }

    fun exportMultiDay(uri: Uri): Result<Unit> =
        repository.exportMultiDayToUri(uri, config, repository.loadAllAttendance(), subgroupFilter)

    fun previewXlsxImport(uri: Uri): Result<ImportedXlsx> = repository.parseXlsxFromUri(uri)

    /**
     * Применяет импортированные дни. merge=true — дополнить/объединить с текущим,
     * false — перезаписать совпадающие дни. После применения пересчитывает статистику.
     */
    fun applyXlsxImport(imported: ImportedXlsx, merge: Boolean): Result<Int> = runCatching {
        var count = 0
        imported.records.forEach { rec ->
            val existing = repository.loadAttendanceOutcome(
                ScheduleCalculator.parseDateOrDefault(rec.date)
            ).record
            val target = if (merge && existing.studentMarks.isNotEmpty()) {
                val merged = existing.studentMarks.toMutableMap()
                rec.studentMarks.forEach { (k, v) -> merged[k] = v }
                rec.copy(studentMarks = merged)
            } else {
                rec
            }
            repository.saveAttendance(target)
            count++
        }
        selectDate(selectedDate)
        recalculateStats()
        count
    }

    /** Полный пересчёт накопительной статистики по всем сохранённым дням. */
    fun recalculateStats() {
        val empty = StatsCalculator.resetStats(config)
        var working = config.copy(stats = empty)
        repository.loadAllAttendance().forEach { rec ->
            val res = StatsCalculator.applySessionToStats(working, rec.date, rec, SubgroupMode.ALL)
            if (res.applied) working = working.copy(stats = res.stats)
        }
        config = repository.persistStats(working.stats ?: empty, working)
        lastAutoCommitAt = repository.lastAutoCommitAt()
    }

    fun importConfig(uri: Uri): Result<JournalConfig> =
        repository.importConfigFromUri(uri).onSuccess { imported ->
            config = imported
            configLoadError = null
            val nextCount = daySchedule.classes.size
            val adjustedMarks = adjustAllExistingMarks(record, nextCount)
            if (adjustedMarks != record.studentMarks) {
                saveAndApplyRecord(record.copy(studentMarks = adjustedMarks))
            }
        }

    private fun updateStudentMark(
        key: String,
        nextMark: com.attendancejournal.app.data.model.StudentDayMark
    ) {
        val updatedMap = record.studentMarks.toMutableMap().apply {
            this[key] = nextMark
        }
        saveAndApplyRecord(record.copy(studentMarks = updatedMap))
    }

    private fun adjustAllExistingMarks(
        targetRecord: DailyAttendanceRecord,
        targetCount: Int
    ) = targetRecord.studentMarks.mapValues { (_, mark) ->
        ScheduleCalculator.adjustMarksForCount(mark, targetCount)
    }

    private fun saveAndApplyRecord(updated: DailyAttendanceRecord) {
        record = updated
        repository.saveAttendance(updated)
    }
}
