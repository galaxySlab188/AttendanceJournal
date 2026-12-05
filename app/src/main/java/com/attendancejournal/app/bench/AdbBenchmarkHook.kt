package com.attendancejournal.app.bench

import android.content.Context
import android.os.Build
import android.os.Debug
import android.util.Log
import com.attendancejournal.app.domain.excel.BenchmarkDatasetFactory
import com.attendancejournal.app.domain.excel.CustomOoxmlExporter
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Лёгкий ADB-хук для замеров CustomOoxmlExporter на реальном телефоне (тег Logcat AJ_BENCH + файлы).
 */
object AdbBenchmarkHook {

    private const val TAG = "AJ_BENCH"

    data class PresetBenchMetrics(
        val presetName: String,
        val coldMs: Double,
        val warmAvgMs: Double,
        val p95Ms: Double,
        val heapDeltaMb: Double,
        val gcCountDelta: Long,
        val gcTimeDeltaMs: Long,
        val xlsxSizeKb: Double
    )

    fun runFromAdb(context: Context, presetArg: String): List<PresetBenchMetrics> {
        val normalized = presetArg.trim().lowercase(Locale.US)
        val targets = when (normalized) {
            "30x30" -> listOf(30 to 30)
            "100x90" -> listOf(100 to 90)
            else -> listOf(30 to 30, 100 to 90)
        }

        val apkSizeBytes = runCatching {
            File(context.applicationInfo.sourceDir).length()
        }.getOrDefault(0L)
        val apkSizeMb = round2(apkSizeBytes.toDouble() / (1024.0 * 1024.0))
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        val cores = Runtime.getRuntime().availableProcessors()

        val logLines = mutableListOf<String>()
        fun emit(line: String) {
            Log.i(TAG, line)
            logLines += line
        }

        emit("[ENV ] device=${Build.MODEL}; api=${Build.VERSION.SDK_INT}; abi=$abi; cores=$cores")
        emit("[APK ] engine=custom; apk_bytes=$apkSizeBytes; apk_mb=$apkSizeMb")

        val results = mutableListOf<PresetBenchMetrics>()
        var sample30x30Bytes: ByteArray? = null

        for ((students, cols) in targets) {
            val presetLabel = "${students}x$cols"
            val dataset = BenchmarkDatasetFactory.generatePreset(students, cols)

            emit("[BENCH] preset=$presetLabel engine=custom starting (1 cold + 10 warm)...")

            System.gc()
            Thread.sleep(150)

            val runtime = Runtime.getRuntime()
            val heapBefore = runtime.totalMemory() - runtime.freeMemory()
            val gcCountBefore = readRuntimeStatLong("art.gc.gc-count")
            val gcTimeBefore = readRuntimeStatLong("art.gc.gc-time")

            val outCold = ByteArrayOutputStream(64 * 1024)
            val tColdStart = System.nanoTime()
            CustomOoxmlExporter.export(dataset, outCold)
            val tColdEnd = System.nanoTime()
            val coldMs = round2((tColdEnd - tColdStart) / 1_000_000.0)
            val coldBytes = outCold.toByteArray()
            if (students == 30 && cols == 30) {
                sample30x30Bytes = coldBytes
            }

            val warmDurations = DoubleArray(10)
            for (i in 0 until 10) {
                val outWarm = ByteArrayOutputStream(coldBytes.size + 1024)
                val t0 = System.nanoTime()
                CustomOoxmlExporter.export(dataset, outWarm)
                val t1 = System.nanoTime()
                warmDurations[i] = (t1 - t0) / 1_000_000.0
            }

            val heapAfter = runtime.totalMemory() - runtime.freeMemory()
            val gcCountAfter = readRuntimeStatLong("art.gc.gc-count")
            val gcTimeAfter = readRuntimeStatLong("art.gc.gc-time")

            val sortedWarm = warmDurations.sortedArray()
            val p95Index = (ceil(0.95 * sortedWarm.size).toInt() - 1).coerceIn(0, sortedWarm.lastIndex)
            val warmAvgMs = round2(warmDurations.average())
            val p95Ms = round2(sortedWarm[p95Index])
            val heapDeltaMb = round2(((heapAfter - heapBefore).coerceAtLeast(0L)).toDouble() / (1024.0 * 1024.0))
            val gcCountDelta = (gcCountAfter - gcCountBefore).coerceAtLeast(0L)
            val gcTimeDeltaMs = (gcTimeAfter - gcTimeBefore).coerceAtLeast(0L)
            val xlsxKb = round2(coldBytes.size.toDouble() / 1024.0)

            val metric = PresetBenchMetrics(
                presetName = presetLabel,
                coldMs = coldMs,
                warmAvgMs = warmAvgMs,
                p95Ms = p95Ms,
                heapDeltaMb = heapDeltaMb,
                gcCountDelta = gcCountDelta,
                gcTimeDeltaMs = gcTimeDeltaMs,
                xlsxSizeKb = xlsxKb
            )
            results += metric
            emit(
                "[OWN  ] preset=$presetLabel cold_ms=$coldMs warm_avg_ms=$warmAvgMs p95_ms=$p95Ms " +
                    "heap_delta_mb=$heapDeltaMb gc_count=$gcCountDelta gc_time_ms=$gcTimeDeltaMs xlsx_kb=$xlsxKb"
            )
        }

        persistLogs(
            context = context,
            abi = abi,
            cores = cores,
            apkSizeBytes = apkSizeBytes,
            apkSizeMb = apkSizeMb,
            metrics = results,
            logLines = logLines,
            sample30x30Bytes = sample30x30Bytes
        )
        emit("[DONE ] logs saved to externalFilesDir/bench_logs")
        return results
    }

    private fun readRuntimeStatLong(key: String): Long =
        runCatching { Debug.getRuntimeStat(key)?.toLongOrNull() ?: 0L }.getOrDefault(0L)

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0

    private fun persistLogs(
        context: Context,
        abi: String,
        cores: Int,
        apkSizeBytes: Long,
        apkSizeMb: Double,
        metrics: List<PresetBenchMetrics>,
        logLines: List<String>,
        sample30x30Bytes: ByteArray?
    ) {
        val dir = context.getExternalFilesDir("bench_logs") ?: File(context.filesDir, "bench_logs")
        dir.mkdirs()
        val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())

        File(dir, "phone_custom_$ts.log").writeText(logLines.joinToString("\n"), Charsets.UTF_8)

        val csvLines = buildList {
            add("engine,preset,model,api,abi,cores,cold_ms,warm_avg_ms,p95_ms,heap_delta_mb,gc_count,gc_time_ms,xlsx_kb,apk_bytes,apk_mb")
            metrics.forEach { m ->
                val safeModel = Build.MODEL.replace(",", " ")
                add("custom,${m.presetName},$safeModel,${Build.VERSION.SDK_INT},$abi,$cores,${m.coldMs},${m.warmAvgMs},${m.p95Ms},${m.heapDeltaMb},${m.gcCountDelta},${m.gcTimeDeltaMs},${m.xlsxSizeKb},$apkSizeBytes,$apkSizeMb")
            }
        }
        File(dir, "phone_custom_$ts.csv").writeText(csvLines.joinToString("\n"), Charsets.UTF_8)

        val jsonText = buildString {
            append("{\n")
            append("  \"engine\": \"custom\",\n")
            append("  \"timestamp\": \"$ts\",\n")
            append("  \"env\": {\n")
            append("    \"model\": \"${Build.MODEL.replace("\"", "\\\"")}\",\n")
            append("    \"api\": ${Build.VERSION.SDK_INT},\n")
            append("    \"abi\": \"$abi\",\n")
            append("    \"cores\": $cores\n")
            append("  },\n")
            append("  \"apkBytes\": $apkSizeBytes,\n")
            append("  \"apkMb\": $apkSizeMb,\n")
            append("  \"presets\": [\n")
            metrics.forEachIndexed { idx, m ->
                val comma = if (idx < metrics.lastIndex) "," else ""
                append("    {\"preset\": \"${m.presetName}\", \"coldMs\": ${m.coldMs}, \"warmAvgMs\": ${m.warmAvgMs}, \"p95Ms\": ${m.p95Ms}, \"heapDeltaMb\": ${m.heapDeltaMb}, \"gcCount\": ${m.gcCountDelta}, \"gcTimeMs\": ${m.gcTimeDeltaMs}, \"xlsxKb\": ${m.xlsxSizeKb}}$comma\n")
            }
            append("  ]\n")
            append("}\n")
        }
        File(dir, "phone_custom_$ts.json").writeText(jsonText, Charsets.UTF_8)

        if (sample30x30Bytes != null) {
            File(dir, "phone_custom_30x30.xlsx").writeBytes(sample30x30Bytes)
        }
    }
}
