package com.attendancejournal.app.data.storage

import android.content.Context
import android.net.Uri
import com.attendancejournal.app.BuildConfig
import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.domain.DemoDataFactory
import kotlinx.serialization.json.Json
import java.io.File
import java.time.LocalDate

class JournalRepository(private val context: Context) {

    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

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
        prefs.edit().putBoolean("personal_include_date", includeDate).apply()
    }

    fun isPersonalMode(): Boolean = BuildConfig.IS_PERSONAL

    fun hasSavedUniversalConfig(): Boolean = configFile.exists()

    fun loadConfig(): JournalConfig {
        if (isPersonalMode()) {
            val raw = context.assets.open("preset.json").bufferedReader().use { it.readText() }
            return json.decodeFromString(JournalConfig.serializer(), raw).normalized()
        }
        if (!configFile.exists()) {
            return DemoDataFactory.createEmptyTemplate()
        }
        return runCatching {
            val raw = configFile.readText()
            json.decodeFromString(JournalConfig.serializer(), raw).normalized()
        }.getOrElse {
            DemoDataFactory.createEmptyTemplate()
        }
    }

    fun saveConfig(config: JournalConfig) {
        if (isPersonalMode()) return
        val normalized = config.normalized()
        configFile.writeText(json.encodeToString(JournalConfig.serializer(), normalized))
    }

    fun encodeConfig(config: JournalConfig): String =
        json.encodeToString(JournalConfig.serializer(), config.normalized())

    fun decodeConfig(rawJson: String): Result<JournalConfig> = runCatching {
        json.decodeFromString(JournalConfig.serializer(), rawJson).normalized()
    }

    fun exportConfigToUri(uri: Uri, config: JournalConfig): Result<Unit> = runCatching {
        val text = encodeConfig(config)
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        } ?: error("Не удалось открыть файл для записи")
    }

    fun importConfigFromUri(uri: Uri): Result<JournalConfig> = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("Не удалось прочитать файл")
        decodeConfig(raw).getOrThrow()
    }

    fun loadAttendance(date: LocalDate): DailyAttendanceRecord {
        val dateStr = date.toString()
        val file = File(attendanceDir, "$dateStr.json")
        if (!file.exists()) {
            return DailyAttendanceRecord(date = dateStr)
        }
        return runCatching {
            json.decodeFromString(DailyAttendanceRecord.serializer(), file.readText())
        }.getOrElse {
            DailyAttendanceRecord(date = dateStr)
        }
    }

    fun saveAttendance(record: DailyAttendanceRecord) {
        val file = File(attendanceDir, "${record.date}.json")
        file.writeText(json.encodeToString(DailyAttendanceRecord.serializer(), record))
    }
}
