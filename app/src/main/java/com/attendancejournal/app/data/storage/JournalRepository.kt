package com.attendancejournal.app.data.storage

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.edit
import com.attendancejournal.app.BuildConfig
import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.domain.DemoDataFactory
import java.io.File
import java.time.LocalDate

class JournalRepository(private val context: Context) {

    private val isoDateRegex = Regex("""^\d{4}-\d{2}-\d{2}$""")

    private val configFile: File
        get() = File(context.filesDir, "config.json")

    private val attendanceDir: File
        get() = File(context.filesDir, "attendance").apply { mkdirs() }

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
                ConfigLoadOutcome.Loaded(config = parsed, isFirstRun = false)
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
