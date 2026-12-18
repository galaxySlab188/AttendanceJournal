package com.attendancejournal.app.domain.excel

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.JournalStats
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.domain.ScheduleCalculator
import com.attendancejournal.app.domain.StatsCalculator
import java.io.BufferedOutputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

data class ExcelStudentRow(
    val number: Int,
    val studentName: String,
    val sessionStatuses: List<String>,
    val statusSummary: String,
    val totalAbsences: Int,
    val excusedAbsences: Int,
    val unexcusedAbsences: Int,
    val lateCount: Int,
    val attendancePercent: Double
)

data class ExcelReportDataset(
    val groupName: String,
    val reportPeriod: String,
    val generatedDate: String,
    val sessionColumnHeaders: List<String> = emptyList(),
    val rows: List<ExcelStudentRow>,
    val cumulativeStats: JournalStats? = null,
    val cumulativeStudentNames: List<String> = emptyList()
)

object ExcelSanitizer {
    private val DANGEROUS_PREFIXES = charArrayOf('=', '+', '-', '@', '\t', '\r')

    // WHY: Предотвращает Excel Formula Injection (DDE / =CMD / =SUM) при открытии отчёта на ПК.
    fun sanitizeFormulaCell(raw: String): String {
        if (raw.isEmpty()) return ""
        return if (DANGEROUS_PREFIXES.any { raw[0] == it }) {
            "'$raw"
        } else {
            raw
        }
    }

    fun stripInvalidXmlChars(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val code = ch.code
            val valid = code == 0x9 || code == 0xA || code == 0xD ||
                (code in 0x20..0xD7FF) || (code in 0xE000..0xFFFD)
            if (valid) sb.append(ch)
        }
        return sb.toString()
    }

    fun escapeXml(raw: String): String {
        val clean = stripInvalidXmlChars(raw)
        val sb = StringBuilder(clean.length + 16)
        for (ch in clean) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun sanitizeExcelText(raw: String): String = escapeXml(sanitizeFormulaCell(raw))

    fun safeFileSlug(groupName: String): String {
        val replaced = groupName.trim()
            .replace(Regex("""[^\p{L}\p{N}_-]+"""), "_")
            .trim('_')
        return replaced.ifEmpty { "journal" }
    }
}

object ExcelReportBuilder {

    private val ruDateFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    fun fromDayRecord(
        config: JournalConfig,
        date: LocalDate,
        record: DailyAttendanceRecord,
        generatedDate: LocalDate = LocalDate.now(),
        filter: SubgroupMode = SubgroupMode.ALL
    ): ExcelReportDataset {
        val daySchedule = ScheduleCalculator.effectiveClassesForDay(config, date, record)
        val classCount = daySchedule.classes.size

        val flatNames = mutableListOf<Pair<Int, String>>()
        config.subgroups.forEachIndexed { sgIdx, sg ->
            sg.students.forEach { st ->
                // Вторая подгруппа не попадает в ведомость выбранной подгруппы.
                if (config.matchesFilter(sgIdx, st, filter)) flatNames += sgIdx to st
            }
        }

        val rows = flatNames.mapIndexed { idx, (sgIdx, studentName) ->
            val mark = ScheduleCalculator.resolveStudentMark(record, sgIdx, studentName, classCount)
            val relevant = ScheduleCalculator.relevantClassIndices(
                classModes = daySchedule.classModes,
                classCount = classCount,
                subgroup = config.subgroupOf(sgIdx, studentName)
            )
            val statuses = relevant.map { i ->
                when {
                    mark.marks.getOrNull(i) == false -> config.absentSymbol
                    mark.late.getOrNull(i) == true -> config.lateSymbol
                    else -> config.presentSymbol
                }
            }
            val absences = relevant.count { mark.marks.getOrNull(it) == false }
            val lateCount = relevant.count { i ->
                mark.marks.getOrNull(i) != false && mark.late.getOrNull(i) == true
            }
            val excused = if (absences > 0 && StatsCalculator.isExcusedReason(mark.reason)) absences else 0
            val unexcused = absences - excused
            val pct = if (relevant.isNotEmpty()) {
                (((relevant.size - absences).toDouble() / relevant.size.toDouble()) * 1000.0).roundToInt() / 10.0
            } else {
                100.0
            }
            val summaryText = buildString {
                if (statuses.isEmpty()) {
                    append("—")
                } else {
                    append(statuses.joinToString(""))
                    if (absences > 0 && !mark.reason.isNullOrBlank()) {
                        append(" (${mark.reason.trim()})")
                    }
                }
            }
            ExcelStudentRow(
                number = idx + 1,
                studentName = studentName,
                sessionStatuses = statuses,
                statusSummary = summaryText,
                totalAbsences = absences,
                excusedAbsences = excused,
                unexcusedAbsences = unexcused,
                lateCount = lateCount,
                attendancePercent = pct
            )
        }

        val stats = config.stats?.takeIf { it.n > 0 || it.s.isNotEmpty() }
        val periodText = buildString {
            append(date.format(ruDateFmt))
            append(" (${daySchedule.activeWeekNumber} нед.")
            if (classCount > 0) {
                append(", пар: $classCount")
            }
            append(")")
        }

        return ExcelReportDataset(
            groupName = config.groupName.ifBlank { "Не указана" },
            reportPeriod = periodText,
            generatedDate = generatedDate.format(ruDateFmt),
            sessionColumnHeaders = emptyList(),
            rows = rows,
            cumulativeStats = stats,
            cumulativeStudentNames = flatNames.map { it.second }
        )
    }
}

/**
 * Генератор минимального валидного .xlsx (OOXML) строго на стандартной библиотеке Java (ZipOutputStream).
 */
object CustomOoxmlExporter {

    private const val STYLE_DEFAULT = 0
    private const val STYLE_TITLE = 1
    private const val STYLE_META = 2
    private const val STYLE_HEADER = 3
    private const val STYLE_CELL_TEXT = 4
    private const val STYLE_CELL_NUM = 5
    private const val STYLE_CELL_PCT = 6
    private const val STYLE_TOTAL_TEXT = 7
    private const val STYLE_TOTAL_NUM = 8
    private const val STYLE_TOTAL_PCT = 9

    fun export(dataset: ExcelReportDataset, output: OutputStream) {
        val hasStatsSheet = dataset.cumulativeStats != null &&
            (dataset.cumulativeStats.n > 0 || dataset.cumulativeStats.s.isNotEmpty()) &&
            dataset.cumulativeStudentNames.isNotEmpty()

        val sheet1Xml = buildMainSheetXml(dataset)
        val sheet2Xml = if (hasStatsSheet) buildStatsSheetXml(dataset) else null

        ZipOutputStream(BufferedOutputStream(output, 16384), StandardCharsets.UTF_8).use { zip ->
            writeEntry(zip, "[Content_Types].xml", buildContentTypesXml(hasStatsSheet))
            writeEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeEntry(zip, "xl/workbook.xml", buildWorkbookXml(hasStatsSheet))
            writeEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(hasStatsSheet))
            writeEntry(zip, "xl/styles.xml", buildStylesXml())
            writeEntry(zip, "xl/worksheets/sheet1.xml", sheet1Xml)
            if (sheet2Xml != null) {
                writeEntry(zip, "xl/worksheets/sheet2.xml", sheet2Xml)
            }
        }
    }

    private fun writeEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(StandardCharsets.UTF_8))
        zip.closeEntry()
    }

    private fun buildContentTypesXml(hasStatsSheet: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
        append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
        append("""<Default Extension="xml" ContentType="application/xml"/>""")
        append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
        append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
        append("""<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        if (hasStatsSheet) {
            append("""<Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
        }
        append("""</Types>""")
    }

    private fun buildRootRelsXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
            """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
            """</Relationships>"""

    private fun buildWorkbookXml(hasStatsSheet: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheets>""")
        append("""<sheet name="Ведомость" sheetId="1" r:id="rId1"/>""")
        if (hasStatsSheet) {
            append("""<sheet name="Статистика" sheetId="2" r:id="rId2"/>""")
        }
        append("""</sheets>""")
        append("""</workbook>""")
    }

    private fun buildWorkbookRelsXml(hasStatsSheet: Boolean): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""")
        if (hasStatsSheet) {
            append("""<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>""")
            append("""<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        } else {
            append("""<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        }
        append("""</Relationships>""")
    }

    private fun buildStylesXml(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
            """<numFmts count="1"><numFmt numFmtId="164" formatCode="0.0&quot;%&quot;"/></numFmts>""" +
            """<fonts count="4">""" +
            """<font><sz val="11"/><name val="Calibri"/><color rgb="FF111827"/></font>""" +
            """<font><b/><sz val="13"/><name val="Calibri"/><color rgb="FF111827"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/><color rgb="FFFFFFFF"/></font>""" +
            """<font><b/><sz val="11"/><name val="Calibri"/><color rgb="FF111827"/></font>""" +
            """</fonts>""" +
            """<fills count="4">""" +
            """<fill><patternFill patternType="none"/></fill>""" +
            """<fill><patternFill patternType="gray125"/></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FF1F2937"/><bgColor indexed="64"/></patternFill></fill>""" +
            """<fill><patternFill patternType="solid"><fgColor rgb="FFF3F4F6"/><bgColor indexed="64"/></patternFill></fill>""" +
            """</fills>""" +
            """<borders count="2">""" +
            """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
            """<border><left style="thin"><color rgb="FFD1D5DB"/></left><right style="thin"><color rgb="FFD1D5DB"/></right><top style="thin"><color rgb="FFD1D5DB"/></top><bottom style="thin"><color rgb="FFD1D5DB"/></bottom><diagonal/></border>""" +
            """</borders>""" +
            """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
            """<cellXfs count="10">""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
            """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
            """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>""" +
            """<xf numFmtId="1" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center"/></xf>""" +
            """<xf numFmtId="1" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """<xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
            """</cellXfs>""" +
            """</styleSheet>"""

    private fun buildMainSheetXml(dataset: ExcelReportDataset): String {
        val useDetailedColumns = dataset.sessionColumnHeaders.isNotEmpty()
        val headers = buildList {
            add("№")
            add("Студент")
            if (useDetailedColumns) {
                addAll(dataset.sessionColumnHeaders)
            } else {
                add("Статусы дня")
            }
            add("Опоздали (ОП)")
            add("Пропуски всего")
            add("Уважительные")
            add("Неуважительные")
            add("% посещаемости")
        }

        val colWidths = IntArray(headers.size) { idx -> max(8, headers[idx].length + 4) }
        val sb = StringBuilder(max(4096, dataset.rows.size * 512))

        // First measure column widths cleanly before emitting XML
        colWidths[0] = max(colWidths[0], 5)
        colWidths[1] = max(colWidths[1], 24)
        dataset.rows.forEach { row ->
            colWidths[0] = max(colWidths[0], row.number.toString().length + 3)
            colWidths[1] = max(colWidths[1], row.studentName.length + 4)
            if (useDetailedColumns) {
                row.sessionStatuses.forEachIndexed { idx, s ->
                    if (2 + idx < colWidths.size) {
                        colWidths[2 + idx] = max(colWidths[2 + idx], s.length + 3)
                    }
                }
            } else {
                colWidths[2] = max(colWidths[2], row.statusSummary.length + 4)
            }
        }
        for (i in colWidths.indices) {
            colWidths[i] = min(46, max(colWidths[i], headers[i].length + 4))
        }

        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("<cols>")
        colWidths.forEachIndexed { idx, w ->
            val colIdx = idx + 1
            sb.append("""<col min="$colIdx" max="$colIdx" width="$w" customWidth="1"/>""")
        }
        sb.append("</cols><sheetData>")

        // Header metadata rows
        appendTextRow(sb, 1, listOf("Ведомость посещаемости — Группа: ${dataset.groupName}"), STYLE_TITLE)
        appendTextRow(sb, 2, listOf("Период / дата отчёта: ${dataset.reportPeriod}"), STYLE_META)
        appendTextRow(sb, 3, listOf("Дата формирования: ${dataset.generatedDate}"), STYLE_META)

        // Table headers (row 5)
        appendTextRow(sb, 5, headers, STYLE_HEADER)

        var rowIdx = 6
        var totalAbs = 0
        var totalExc = 0
        var totalUnexc = 0
        var totalLate = 0
        var pctSum = 0.0

        dataset.rows.forEach { studentRow ->
            totalAbs += studentRow.totalAbsences
            totalExc += studentRow.excusedAbsences
            totalUnexc += studentRow.unexcusedAbsences
            totalLate += studentRow.lateCount
            pctSum += studentRow.attendancePercent

            sb.append("""<row r="$rowIdx">""")
            var col = 0
            appendNumCell(sb, col++, rowIdx, studentRow.number, STYLE_CELL_NUM)
            appendStrCell(sb, col++, rowIdx, studentRow.studentName, STYLE_CELL_TEXT)
            if (useDetailedColumns) {
                for (i in dataset.sessionColumnHeaders.indices) {
                    val status = studentRow.sessionStatuses.getOrElse(i) { "" }
                    appendStrCell(sb, col++, rowIdx, status, STYLE_CELL_TEXT)
                }
            } else {
                appendStrCell(sb, col++, rowIdx, studentRow.statusSummary, STYLE_CELL_TEXT)
            }
            appendNumCell(sb, col++, rowIdx, studentRow.lateCount, STYLE_CELL_NUM)
            appendNumCell(sb, col++, rowIdx, studentRow.totalAbsences, STYLE_CELL_NUM)
            appendNumCell(sb, col++, rowIdx, studentRow.excusedAbsences, STYLE_CELL_NUM)
            appendNumCell(sb, col++, rowIdx, studentRow.unexcusedAbsences, STYLE_CELL_NUM)
            appendPctCell(sb, col, rowIdx, studentRow.attendancePercent, STYLE_CELL_PCT)
            sb.append("</row>")
            rowIdx += 1
        }

        val avgPct = if (dataset.rows.isNotEmpty()) {
            ((pctSum / dataset.rows.size.toDouble()) * 10.0).roundToInt() / 10.0
        } else {
            100.0
        }

        // Totals row
        sb.append("""<row r="$rowIdx">""")
        var tCol = 0
        appendStrCell(sb, tCol++, rowIdx, "", STYLE_TOTAL_TEXT)
        appendStrCell(sb, tCol++, rowIdx, "Итого (${dataset.rows.size} чел.)", STYLE_TOTAL_TEXT)
        val statusColCount = if (useDetailedColumns) dataset.sessionColumnHeaders.size else 1
        repeat(statusColCount) {
            appendStrCell(sb, tCol++, rowIdx, "", STYLE_TOTAL_TEXT)
        }
        appendNumCell(sb, tCol++, rowIdx, totalLate, STYLE_TOTAL_NUM)
        appendNumCell(sb, tCol++, rowIdx, totalAbs, STYLE_TOTAL_NUM)
        appendNumCell(sb, tCol++, rowIdx, totalExc, STYLE_TOTAL_NUM)
        appendNumCell(sb, tCol++, rowIdx, totalUnexc, STYLE_TOTAL_NUM)
        appendPctCell(sb, tCol, rowIdx, avgPct, STYLE_TOTAL_PCT)
        sb.append("</row>")

        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun buildStatsSheetXml(dataset: ExcelReportDataset): String {
        val stats = (dataset.cumulativeStats ?: JournalStats()).normalized(dataset.cumulativeStudentNames.size)
        val headers = listOf("№", "Студент", "Присутствовал", "Опоздали (ОП)", "Уважительные", "Неуважительные", "Всего", "% посещаемости")
        val widths = intArrayOf(6, 28, 16, 16, 16, 18, 12, 18)
        dataset.cumulativeStudentNames.forEach { name ->
            widths[1] = min(46, max(widths[1], name.length + 4))
        }

        val sb = StringBuilder(2048)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><cols>""")
        widths.forEachIndexed { idx, w ->
            sb.append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
        }
        sb.append("</cols><sheetData>")

        appendTextRow(sb, 1, listOf("Накопительная статистика — ${dataset.groupName}"), STYLE_TITLE)
        appendTextRow(sb, 2, listOf("Учтено занятий: ${stats.n} • Последняя сессия: ${stats.last.ifBlank { "—" }}"), STYLE_META)
        appendTextRow(sb, 3, listOf("Дата формирования: ${dataset.generatedDate}"), STYLE_META)
        appendTextRow(sb, 5, headers, STYLE_HEADER)

        var rowIdx = 6
        var sumP = 0
        var sumL = 0
        var sumE = 0
        var sumU = 0
        dataset.cumulativeStudentNames.forEachIndexed { idx, name ->
            val quad = stats.s[idx.toString()] ?: listOf(0, 0, 0, 0)
            val p = quad.getOrElse(0) { 0 }.coerceAtLeast(0)
            val e = quad.getOrElse(1) { 0 }.coerceAtLeast(0)
            val u = quad.getOrElse(2) { 0 }.coerceAtLeast(0)
            val l = quad.getOrElse(3) { 0 }.coerceAtLeast(0)
            val total = p + l + e + u
            val pct = if (total > 0) (((p + l).toDouble() / total.toDouble()) * 1000.0).roundToInt() / 10.0 else 100.0
            sumP += p
            sumL += l
            sumE += e
            sumU += u

            sb.append("""<row r="$rowIdx">""")
            appendNumCell(sb, 0, rowIdx, idx + 1, STYLE_CELL_NUM)
            appendStrCell(sb, 1, rowIdx, name, STYLE_CELL_TEXT)
            appendNumCell(sb, 2, rowIdx, p, STYLE_CELL_NUM)
            appendNumCell(sb, 3, rowIdx, l, STYLE_CELL_NUM)
            appendNumCell(sb, 4, rowIdx, e, STYLE_CELL_NUM)
            appendNumCell(sb, 5, rowIdx, u, STYLE_CELL_NUM)
            appendNumCell(sb, 6, rowIdx, total, STYLE_CELL_NUM)
            appendPctCell(sb, 7, rowIdx, pct, STYLE_CELL_PCT)
            sb.append("</row>")
            rowIdx += 1
        }

        val grandTotal = sumP + sumL + sumE + sumU
        val avgPct = if (grandTotal > 0) (((sumP + sumL).toDouble() / grandTotal.toDouble()) * 1000.0).roundToInt() / 10.0 else 100.0
        sb.append("""<row r="$rowIdx">""")
        appendStrCell(sb, 0, rowIdx, "", STYLE_TOTAL_TEXT)
        appendStrCell(sb, 1, rowIdx, "Итого", STYLE_TOTAL_TEXT)
        appendNumCell(sb, 2, rowIdx, sumP, STYLE_TOTAL_NUM)
        appendNumCell(sb, 3, rowIdx, sumL, STYLE_TOTAL_NUM)
        appendNumCell(sb, 4, rowIdx, sumE, STYLE_TOTAL_NUM)
        appendNumCell(sb, 5, rowIdx, sumU, STYLE_TOTAL_NUM)
        appendNumCell(sb, 6, rowIdx, grandTotal, STYLE_TOTAL_NUM)
        appendPctCell(sb, 7, rowIdx, avgPct, STYLE_TOTAL_PCT)
        sb.append("</row></sheetData></worksheet>")
        return sb.toString()
    }

    private fun appendTextRow(sb: StringBuilder, rowNum: Int, values: List<String>, styleId: Int) {
        sb.append("""<row r="$rowNum">""")
        values.forEachIndexed { colIdx, text ->
            appendStrCell(sb, colIdx, rowNum, text, styleId)
        }
        sb.append("</row>")
    }

    private fun appendStrCell(sb: StringBuilder, colIdx: Int, rowNum: Int, value: String, styleId: Int) {
        val ref = colLetters(colIdx) + rowNum
        val safe = ExcelSanitizer.sanitizeExcelText(value)
        sb.append("""<c r="$ref" s="$styleId" t="inlineStr"><is><t xml:space="preserve">$safe</t></is></c>""")
    }

    private fun appendNumCell(sb: StringBuilder, colIdx: Int, rowNum: Int, value: Int, styleId: Int) {
        val ref = colLetters(colIdx) + rowNum
        sb.append("""<c r="$ref" s="$styleId"><v>$value</v></c>""")
    }

    private fun appendPctCell(sb: StringBuilder, colIdx: Int, rowNum: Int, value: Double, styleId: Int) {
        val ref = colLetters(colIdx) + rowNum
        val formatted = String.format(Locale.US, "%.1f", value)
        sb.append("""<c r="$ref" s="$styleId"><v>$formatted</v></c>""")
    }

    // ---------- Многодневный экспорт (v1.2.0) ----------

    private fun selectedStudents(config: JournalConfig, filter: SubgroupMode): List<Pair<Int, String>> {
        val out = ArrayList<Pair<Int, String>>()
        config.subgroups.forEachIndexed { sgIdx, sg ->
            sg.students.forEach { st -> if (config.matchesFilter(sgIdx, st, filter)) out += sgIdx to st }
        }
        return out
    }

    private fun subgroupLabel(config: JournalConfig, sgIdx: Int, name: String): String =
        when (config.subgroupOf(sgIdx, name).name) {
            "GROUP_A" -> "А"
            "GROUP_B" -> "Б"
            else -> "—"
        }

    fun exportMultiDay(
        config: JournalConfig,
        records: List<DailyAttendanceRecord>,
        filter: SubgroupMode,
        output: OutputStream
    ) {
        val sorted = records.sortedBy { it.date }
        val summaryXml = buildMultiDaySummaryXml(config, sorted, filter)
        val metaXml = buildMultiDayMetaXml(config, sorted, filter)
        ZipOutputStream(BufferedOutputStream(output, 16384), StandardCharsets.UTF_8).use { zip ->
            writeEntry(zip, "[Content_Types].xml", buildContentTypesXml(true))
            writeEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeEntry(zip, "xl/workbook.xml", buildMultiDayWorkbookXml())
            writeEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(true))
            writeEntry(zip, "xl/styles.xml", buildStylesXml())
            writeEntry(zip, "xl/worksheets/sheet1.xml", summaryXml)
            writeEntry(zip, "xl/worksheets/sheet2.xml", metaXml)
        }
    }

    private fun buildMultiDayWorkbookXml(): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        append("""<sheets>""")
        append("""<sheet name="Сводка" sheetId="1" r:id="rId1"/>""")
        append("""<sheet name="AJ_META_V1" sheetId="2" r:id="rId2"/>""")
        append("""</sheets>""")
        append("""</workbook>""")
    }

    private fun buildMultiDaySummaryXml(
        config: JournalConfig,
        records: List<DailyAttendanceRecord>,
        filter: SubgroupMode
    ): String {
        val students = selectedStudents(config, filter)
        val serial = DateTimeFormatter.ofPattern("dd.MM")
        val headers = ArrayList<String>()
        headers += "№"
        headers += "Студент"
        headers += "Подгруппа"
        records.forEach { rec -> headers += (ScheduleCalculator.parseDateOrNull(rec.date)?.format(serial) ?: rec.date) }
        headers += "Опоздания (ОП)"
        headers += "Пропуски"
        headers += "Уважительные"
        headers += "Неуважительные"
        headers += "%"

        val sb = StringBuilder(max(4096, students.size * records.size * 48))
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><cols>""")
        headers.forEachIndexed { idx, header ->
            val w = when (idx) {
                0 -> 5
                1 -> 28
                2 -> 12
                else -> max(12, header.length + 4)
            }
            sb.append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
        }
        sb.append("</cols><sheetData>")
        appendTextRow(sb, 1, listOf("Сводная ведомость — ${config.groupName.ifBlank { "Группа" }}"), STYLE_TITLE)
        appendTextRow(sb, 2, listOf("Дней: ${records.size} · студентов: ${students.size}"), STYLE_META)
        appendTextRow(sb, 4, headers, STYLE_HEADER)

        var rowIdx = 5
        students.forEachIndexed { idx, (sgIdx, name) ->
            sb.append("""<row r="$rowIdx">""")
            var col = 0
            appendNumCell(sb, col++, rowIdx, idx + 1, STYLE_CELL_NUM)
            appendStrCell(sb, col++, rowIdx, name, STYLE_CELL_TEXT)
            appendStrCell(sb, col++, rowIdx, subgroupLabel(config, sgIdx, name), STYLE_CELL_TEXT)

            var absences = 0
            var excused = 0
            var unexcused = 0
            var lateSlots = 0
            var presentSlots = 0
            var totalSlots = 0
            records.forEach { rec ->
                val eff = ScheduleCalculator.effectiveClassesForDay(
                    config, ScheduleCalculator.parseDateOrDefault(rec.date), rec
                )
                val classCount = eff.classes.size
                val relevant = ScheduleCalculator.relevantClassIndices(
                    classModes = eff.classModes,
                    classCount = classCount,
                    subgroup = config.subgroupOf(sgIdx, name)
                )
                if (classCount <= 0 || relevant.isEmpty()) {
                    appendStrCell(sb, col++, rowIdx, "—", STYLE_CELL_TEXT)
                } else {
                    val mark = ScheduleCalculator.resolveStudentMark(rec, sgIdx, name, classCount)
                    val dayAbs = relevant.count { mark.marks.getOrNull(it) == false }
                    val dayLate = relevant.count { i ->
                        mark.marks.getOrNull(i) != false && mark.late.getOrNull(i) == true
                    }
                    val dayExc = if (dayAbs > 0 && StatsCalculator.isExcusedReason(mark.reason)) dayAbs else 0
                    absences += dayAbs
                    excused += dayExc
                    unexcused += dayAbs - dayExc
                    lateSlots += dayLate
                    presentSlots += relevant.size - dayAbs
                    totalSlots += relevant.size
                    val status = buildString {
                        append(relevant.joinToString("") { i ->
                            when {
                                mark.marks.getOrNull(i) == false -> config.absentSymbol
                                mark.late.getOrNull(i) == true -> config.lateSymbol
                                else -> config.presentSymbol
                            }
                        })
                        if (dayAbs > 0 && !mark.reason.isNullOrBlank()) append(" (").append(mark.reason.trim()).append(")")
                    }
                    appendStrCell(sb, col++, rowIdx, status, STYLE_CELL_TEXT)
                }
            }
            val pct = if (totalSlots > 0) ((presentSlots.toDouble() / totalSlots) * 1000.0).roundToInt() / 10.0 else 100.0
            appendNumCell(sb, col++, rowIdx, lateSlots, STYLE_CELL_NUM)
            appendNumCell(sb, col++, rowIdx, absences, STYLE_CELL_NUM)
            appendNumCell(sb, col++, rowIdx, excused, STYLE_CELL_NUM)
            appendNumCell(sb, col++, rowIdx, unexcused, STYLE_CELL_NUM)
            appendPctCell(sb, col, rowIdx, pct, STYLE_CELL_PCT)
            sb.append("</row>")
            rowIdx += 1
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    private fun buildMultiDayMetaXml(
        config: JournalConfig,
        records: List<DailyAttendanceRecord>,
        filter: SubgroupMode
    ): String {
        val students = selectedStudents(config, filter)
        val rows = ArrayList<List<String>>()
        rows += listOf("AJ_META_V1", "1")
        rows += listOf("GROUP", config.groupName)
        rows += listOf("PRESENT", config.presentSymbol, "ABSENT", config.absentSymbol, "LATE", config.lateSymbol)
        rows += listOf("REASONS", config.reasons.joinToString(","))
        rows += listOf(
            "SUBGROUPS",
            students.joinToString(";") { (sgIdx, name) ->
                "${ScheduleCalculator.studentKey(sgIdx, name)}=${config.subgroupOf(sgIdx, name).name}"
            }
        )
        rows += listOf("")
        rows += listOf(
            "TYPE", "DATE", "WEEKOVERRIDE", "CLASSCOUNTOVERRIDE", "CUSTOM",
            "SUBJECTS", "STUDENTKEY", "STUDENTNAME", "SUBGROUP", "MARKS", "REASON"
        )
        records.forEach { rec ->
            val eff = ScheduleCalculator.effectiveClassesForDay(
                config, ScheduleCalculator.parseDateOrDefault(rec.date), rec
            )
            rows += listOf(
                "DAY", rec.date,
                rec.weekOverride?.toString() ?: "",
                rec.classCountOverride?.toString() ?: "",
                if (rec.customClasses != null) "1" else "0",
                eff.classes.joinToString("|")
            )
            students.forEach { (sgIdx, name) ->
                val mark = ScheduleCalculator.resolveStudentMark(rec, sgIdx, name, eff.classes.size)
                rows += listOf(
                    "MARK", rec.date, "", "", "", "",
                    ScheduleCalculator.studentKey(sgIdx, name), name,
                    config.subgroupOf(sgIdx, name).name,
                    mark.marks.mapIndexed { i, isPresent ->
                        when {
                            !isPresent -> "0"
                            mark.late.getOrNull(i) == true -> "2"
                            else -> "1"
                        }
                    }.joinToString(""),
                    mark.reason.orEmpty()
                )
            }
        }

        val widths = intArrayOf(10, 12, 15, 19, 8, 42, 20, 28, 12, 12, 14)
        val sb = StringBuilder(rows.size * 96)
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><cols>""")
        widths.forEachIndexed { idx, w ->
            sb.append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
        }
        sb.append("</cols><sheetData>")
        rows.forEachIndexed { idx, values ->
            appendTextRow(sb, idx + 1, values, STYLE_CELL_TEXT)
        }
        sb.append("</sheetData></worksheet>")
        return sb.toString()
    }

    internal fun colLetters(zeroBasedIndex: Int): String {
        var idx = zeroBasedIndex
        val chars = StringBuilder(3)
        while (idx >= 0) {
            chars.append(('A'.code + (idx % 26)).toChar())
            idx = (idx / 26) - 1
        }
        return chars.reverse().toString()
    }
}
