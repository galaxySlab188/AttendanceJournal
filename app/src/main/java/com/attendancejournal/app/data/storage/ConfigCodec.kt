package com.attendancejournal.app.data.storage

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

sealed interface ConfigLoadOutcome {
    data class Loaded(val config: JournalConfig, val isFirstRun: Boolean) : ConfigLoadOutcome
    data class Corrupted(val message: String, val backupFileName: String?) : ConfigLoadOutcome
    data class PersonalPresetError(val message: String) : ConfigLoadOutcome
}

data class AttendanceLoadOutcome(
    val record: DailyAttendanceRecord,
    val warningMessage: String? = null
)

object ConfigStorageHelper {

    const val MAX_IMPORT_BYTES: Int = 1024 * 1024 // 1 MB guard against OOM

    val json: Json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
        coerceInputValues = true
    }

    fun decodeConfig(rawJson: String): Result<JournalConfig> = runCatching {
        require(rawJson.isNotBlank()) { "Файл конфигурации пуст" }
        json.decodeFromString(JournalConfig.serializer(), rawJson).normalized()
    }

    fun encodeConfig(config: JournalConfig): String =
        json.encodeToString(JournalConfig.serializer(), config.normalized())

    fun readStreamWithLimit(input: InputStream, maxBytes: Int = MAX_IMPORT_BYTES): String {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) {
                error("Файл слишком большой (максимум ${maxBytes / 1024} КБ)")
            }
            out.write(buffer, 0, read)
        }
        return out.toString(Charsets.UTF_8.name())
    }

    fun writeTextAtomically(target: File, content: String) {
        val parent = target.parentFile ?: error("Некорректный путь сохранения")
        if (!parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent, "${target.name}.tmp")
        tmpFile.outputStream().use { stream ->
            stream.write(content.toByteArray(Charsets.UTF_8))
            stream.fd.sync()
        }
        try {
            Files.move(
                tmpFile.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(
                tmpFile.toPath(),
                target.toPath(),
                StandardCopyOption.REPLACE_EXISTING
            )
        }
    }

    fun backupCorruptedFile(file: File): String? {
        if (!file.exists()) return null
        val backup = File(file.parentFile, "${file.name}.bak")
        return runCatching {
            file.copyTo(backup, overwrite = true)
            backup.name
        }.getOrNull()
    }

    fun loadUniversalConfigFile(configFile: File, defaultEmpty: () -> JournalConfig): ConfigLoadOutcome {
        if (!configFile.exists()) {
            return ConfigLoadOutcome.Loaded(config = defaultEmpty(), isFirstRun = true)
        }
        return try {
            val raw = configFile.readText(Charsets.UTF_8)
            val parsed = decodeConfig(raw).getOrThrow()
            ConfigLoadOutcome.Loaded(config = parsed, isFirstRun = false)
        } catch (err: Exception) {
            val backupName = backupCorruptedFile(configFile)
            ConfigLoadOutcome.Corrupted(
                message = "Не удалось прочитать сохранённый конфиг (${err.message ?: "ошибка формата"}).",
                backupFileName = backupName
            )
        }
    }

    fun importAndPersistConfig(rawJson: String, configFile: File): Result<JournalConfig> =
        decodeConfig(rawJson).mapCatching { validConfig ->
            writeTextAtomically(configFile, encodeConfig(validConfig))
            validConfig
        }
}
