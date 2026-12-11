package com.attendancejournal.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.content.edit
import com.attendancejournal.app.BuildConfig
import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.JournalStats
import com.attendancejournal.app.data.model.PersonalConfigOverlay
import com.attendancejournal.app.domain.DemoDataFactory
import com.attendancejournal.app.domain.excel.CustomOoxmlExporter
import com.attendancejournal.app.domain.excel.ExcelReportDataset
import com.attendancejournal.app.domain.excel.ExcelSanitizer
import java.io.File
import java.time.LocalDate

class JournalRepository(private val context: Context) {

    private val isoDateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")

    private val configFile: File
        get() = File(context.filesDir, "config.json")

    private val personalStatsFile: File
        get() = File(context.filesDir, "personal_stats.json")

    private val attendanceDir: File
        get() = File(context.filesDir, "attendance").apply { mkdirs() }

    private val exportsDir: File
        get() = File(context.cacheDir, "exports").apply { mkdirs() }

    private val prefs by lazy {
        context.getSharedPreferences("attendance_ui_prefs", Context.MODE_PRIVATE)
    }

    fun loadPersonalIncludeDate(): Boolean? =
        if (prefs.contains("personal_include_date")) {
            prefs.getBoolean("personal_include_date", false)
        } else {
            null
        }

    fun savePersonalIncludeDate(includeDate: Boolean) {
        prefs.edit { putBoolean("personal_include_date", includeDate) }
    }

    fun loadUseDynamicColor(): Boolean =
        prefs.getBoolean("use_dynamic_color", false)

    fun saveUseDynamicColor(enabled: Boolean) {
        prefs.edit { putBoolean("use_dynamic_color", enabled) }
    }

    fun isPersonalMode(): Boolean = BuildConfig.IS_PERSONAL

    fun hasSavedUniversalConfig(): Boolean = configFile.exists()

    fun loadConfigOutcome(): ConfigLoadOutcome {
        if (isPersonalMode()) {
            return runCatching {
                val raw = context.assets.open("preset.json").use { input ->
                    ConfigStorageHelper.readStreamWithLimit(input)
                }
                val parsed = ConfigStorageHelper.decodeConfig(raw).getOrThrow()
                val persistedStats = loadPersonalStatsOverlay()
                val overlay = loadPersonalOverlay()
                val merged = parsed
                    .let { if (persistedStats != null) it.copy(stats = persistedStats) else it }
                    .let { if (overlay != null) applyPersonalOverlay(it, overlay) else it }
                    .normalized()
                ConfigLoadOutcome.Loaded(config = merged, isFirstRun = false)
            }.getOrElse { err ->
                ConfigLoadOutcome.PersonalPresetError(
                    "Ошибка загрузки встроенного preset.json: ${err.message ?: "повреждён или отсутствует"}"
                )
            }
        }
        return ConfigStorageHelper.loadUniversalConfigFile(
            configFile = configFile,
            defaultEmpty = { DemoDataFactory.createEmptyTemplate() }
        )
    }

    private fun loadPersonalStatsOverlay(): JournalStats? {
        if (!personalStatsFile.exists()) return null
        return runCatching {
            val raw = personalStatsFile.readText(Charsets.UTF_8)
            ConfigStorageHelper.json.decodeFromString(JournalStats.serializer(), raw)
        }.getOrNull()
    }

    fun loadPersonalOverlay(): PersonalConfigOverlay? =
        prefs.getString("personal_config_overlay", null)?.let { raw ->
            runCatching {
                ConfigStorageHelper.json.decodeFromString(PersonalConfigOverlay.serializer(), raw)
            }.getOrNull()
        }

    fun savePersonalOverlay(overlay: PersonalConfigOverlay) {
        val encoded = ConfigStorageHelper.json.encodeToString(PersonalConfigOverlay.serializer(), overlay)
        prefs.edit { putString("personal_config_overlay", encoded) }
    }

    private fun applyPersonalOverlay(config: JournalConfig, overlay: PersonalConfigOverlay): JournalConfig {
        if (overlay.studentSubgroups.isEmpty() && overlay.scheduleClassModes.isEmpty()) return config
        val mergedSubgroups = if (overlay.studentSubgroups.isNotEmpty()) {
            overlay.studentSubgroups
        } else {
            config.studentSubgroups
        }
        val mergedSchedule = config.schedule.map { week ->
            val modes = overlay.scheduleClassModes[week.weekNumber.toString()]
            if (modes != null) week.copy(classModes = modes) else week
        }
        return config.copy(studentSubgroups = mergedSubgroups, schedule = mergedSchedule)
    }

    fun persistStats(stats: JournalStats, currentConfig: JournalConfig): JournalConfig {
        val totalStudents = currentConfig.subgroups.sumOf { it.students.size }
        val normalizedStats = stats.normalized(totalStudents)
        val updatedConfig = currentConfig.copy(stats = normalizedStats).normalized()
        if (isPersonalMode()) {
            val encoded = ConfigStorageHelper.json.encodeToString(JournalStats.serializer(), normalizedStats)
            ConfigStorageHelper.writeTextAtomically(personalStatsFile, encoded)
        } else {
            saveConfig(updatedConfig)
        }
        return updatedConfig
    }

    fun exportExcelToUri(uri: Uri, dataset: ExcelReportDataset): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(uri, "w")?.use { out ->
            CustomOoxmlExporter.export(dataset, out)
            out.flush()
        } ?: error("Не удалось открыть файл для записи")
    }

    fun createShareableExcelFile(dataset: ExcelReportDataset, isoDate: String): Result<Uri> = runCatching {
        val slug = ExcelSanitizer.safeFileSlug(dataset.groupName)
        val outFile = File(exportsDir, "attendance_${slug}_$isoDate.xlsx")
        outFile.outputStream().use { out ->
            CustomOoxmlExporter.export(dataset, out)
            out.flush()
        }
        FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            outFile
        )
    }

    fun saveConfig(config: JournalConfig) {
        if (isPersonalMode()) return
        val content = ConfigStorageHelper.encodeConfig(config)
        ConfigStorageHelper.writeTextAtomically(configFile, content)
    }

    fun encodeConfig(config: JournalConfig): String =
        ConfigStorageHelper.encodeConfig(config)

    fun exportConfigToUri(uri: Uri, config: JournalConfig): Result<Unit> = runCatching {
        val text = encodeConfig(config)
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
            out.flush()
        } ?: error("Не удалось открыть файл для записи")
    }

    fun importConfigFromUri(uri: Uri): Result<JournalConfig> = runCatching {
        checkUriSizeWithinLimit(uri)
        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            ConfigStorageHelper.readStreamWithLimit(input)
        } ?: error("Не удалось прочитать файл")
        ConfigStorageHelper.importAndPersistConfig(raw, configFile).getOrThrow()
    }

    private fun checkUriSizeWithinLimit(uri: Uri) {
        if (uri.scheme != "content" && uri.scheme != "file") {
            error("Неподдерживаемая схема URI")
        }
        if (uri.scheme == "content") {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        val size = cursor.getLong(idx)
                        if (size > ConfigStorageHelper.MAX_IMPORT_BYTES) {
                            error("Файл слишком большой (максимум ${ConfigStorageHelper.MAX_IMPORT_BYTES / 1024} КБ)")
                        }
                    }
                }
            }
        }
    }

    private fun safeAttendanceFile(dateStr: String): File {
        require(isoDateRegex.matches(dateStr)) { "Некорректный формат даты" }
        val baseDir = attendanceDir.canonicalFile
        val target = File(baseDir, "$dateStr.json").canonicalFile
        require(target.parentFile == baseDir) { "Небезопасный путь файла посещаемости" }
        return target
    }

    fun loadAttendanceOutcome(date: LocalDate): AttendanceLoadOutcome {
        val dateStr = date.toString()
        val file = safeAttendanceFile(dateStr)
        if (!file.exists()) {
            return AttendanceLoadOutcome(DailyAttendanceRecord(date = dateStr))
        }
        return try {
            val raw = file.readText(Charsets.UTF_8)
            val parsed = ConfigStorageHelper.json.decodeFromString(DailyAttendanceRecord.serializer(), raw)
            AttendanceLoadOutcome(parsed)
        } catch (_: Exception) {
            val backupName = ConfigStorageHelper.backupCorruptedFile(file)
            AttendanceLoadOutcome(
                record = DailyAttendanceRecord(date = dateStr),
                warningMessage = if (backupName != null) {
                    "Файл отметок за $dateStr повреждён (сохранена копия $backupName)"
                } else {
                    "Файл отметок за $dateStr повреждён"
                }
            )
        }
    }

    fun saveAttendance(record: DailyAttendanceRecord) {
        val file = safeAttendanceFile(record.date)
        val encoded = ConfigStorageHelper.json.encodeToString(DailyAttendanceRecord.serializer(), record)
        ConfigStorageHelper.writeTextAtomically(file, encoded)
    }
}
