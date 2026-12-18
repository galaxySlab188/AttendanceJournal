package com.attendancejournal.app.crash

import android.content.Context
import android.os.Build
import android.os.Process
import com.attendancejournal.app.BuildConfig
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Локальный перехватчик необработанных исключений.
 * Пишет краткий отчёт в filesDir/crash_reports/pending_crash.txt и на следующем
 * запуске MainActivity показывает причину сбоя с кнопкой копирования.
 * Данные никуда не отправляются (152-ФЗ): отчёт остаётся на устройстве.
 */
object CrashHandler {

    private const val CRASH_DIR = "crash_reports"
    private const val PENDING_FILE = "pending_crash.txt"
    private const val MAX_REPORT_CHARS = 64_000
    private const val REASON_PREFIX = "Reason: "

    fun install(context: Context) {
        val appContext = context.applicationContext
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current is CrashUncaughtExceptionHandler) return
        Thread.setDefaultUncaughtExceptionHandler(CrashUncaughtExceptionHandler(appContext, current))
    }

    fun readPendingCrash(context: Context): String? {
        val file = pendingFile(context)
        return runCatching {
            if (!file.exists()) return@runCatching null
            file.bufferedReader(Charsets.UTF_8).use { reader ->
                val buffer = CharArray(MAX_REPORT_CHARS)
                val read = reader.read(buffer)
                if (read <= 0) null else String(buffer, 0, read)
            }
        }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun clearPendingCrash(context: Context) {
        runCatching { pendingFile(context).delete() }
    }

    fun extractReason(report: String): String =
        report.lineSequence()
            .firstOrNull { it.startsWith(REASON_PREFIX) }
            ?.removePrefix(REASON_PREFIX)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: report.lineSequence()
                .firstOrNull { it.contains("Exception") || it.contains("Error") }
                ?.trim()
            ?: report.lineSequence().firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            ?: "Неизвестная ошибка"

    internal fun formatReport(
        timestamp: Long,
        thread: Thread,
        error: Throwable,
        deviceInfo: String,
        appInfo: String
    ): String {
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestamp))
        val stack = StringWriter().also { sw ->
            PrintWriter(sw).use { pw -> error.printStackTrace(pw) }
        }.toString()
        val reason = buildString {
            append(error.javaClass.name)
            val message = error.message?.trim()
            if (!message.isNullOrEmpty()) append(": ").append(message)
        }
        val header = buildString {
            appendLine("AttendanceJournal crash report")
            appendLine("Time: $time")
            appendLine("App: $appInfo")
            appendLine("Device: $deviceInfo")
            appendLine("Thread: ${thread.name}")
            appendLine("$REASON_PREFIX$reason")
            appendLine("Stack trace:")
        }
        return (header + stack).take(MAX_REPORT_CHARS)
    }

    private fun writePendingCrash(context: Context, report: String) {
        val dir = File(context.filesDir, CRASH_DIR).apply { mkdirs() }
        val target = File(dir, PENDING_FILE)
        val tmp = File(dir, "$PENDING_FILE.tmp")
        tmp.writeText(report, Charsets.UTF_8)
        if (target.exists()) target.delete()
        if (!tmp.renameTo(target)) {
            target.writeText(report, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun pendingFile(context: Context): File =
        File(File(context.filesDir, CRASH_DIR), PENDING_FILE)

    private class CrashUncaughtExceptionHandler(
        private val appContext: Context,
        private val previous: Thread.UncaughtExceptionHandler?
    ) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            runCatching {
                val report = formatReport(
                    timestamp = System.currentTimeMillis(),
                    thread = thread,
                    error = error,
                    deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL}, " +
                        "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                    appInfo = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), " +
                        "${BuildConfig.BUILD_TYPE}, ${BuildConfig.FLAVOR}"
                )
                writePendingCrash(appContext, report)
            }
            previous?.let { handler ->
                runCatching { handler.uncaughtException(thread, error) }
            }
            Process.killProcess(Process.myPid())
            kotlin.system.exitProcess(10)
        }
    }
}
