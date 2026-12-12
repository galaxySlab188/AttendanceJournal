package com.attendancejournal.app.domain.excel

import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.StudentDayMark
import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.BufferedInputStream
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ImportedXlsx(
    val records: List<DailyAttendanceRecord>,
    val groupName: String,
    val dates: List<String>,
    val studentCount: Int,
    val studentSubgroups: Map<String, String> = emptyMap(),
    val warnings: List<String> = emptyList()
)

/**
 * Парсер сводного .xlsx (AJ_META_V1) без тяжёлых библиотек: только
 * java.util.zip.ZipInputStream и стандартный XML-парсер платформы (JAXP/DOM).
 * Понимает файлы Android (inlineStr) и веб-версии (sharedStrings, SheetJS).
 */
object CustomOoxmlImporter {

    private const val META_SHEET = "AJ_META_V1"
    private const val MAX_BYTES = 30L * 1024 * 1024
    private val ISO_DATE = Regex("""\d{4}-\d{2}-\d{2}""")
    private val NEEDED = setOf(
        "[Content_Types].xml",
        "xl/workbook.xml",
        "xl/_rels/workbook.xml.rels",
        "xl/sharedStrings.xml"
    )

    fun parse(input: InputStream): ImportedXlsx {
        val files = unzip(input)
        val shared = parseSharedStrings(files["xl/sharedStrings.xml"]?.toString(Charsets.UTF_8))
        val sheetPath = resolveMetaSheetPath(files)
        val sheetXml = files[sheetPath]?.toString(Charsets.UTF_8)
            ?: error("В файле .xlsx не найден лист $META_SHEET")
        val rows = parseSheetRows(sheetXml, shared)
        return buildImport(rows)
    }

    // ---------- ZIP ----------
    private fun unzip(input: InputStream): Map<String, ByteArray> {
        val files = LinkedHashMap<String, ByteArray>()
        var total = 0L
        ZipInputStream(BufferedInputStream(input)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val name = entry.name.replace('\\', '/')
                    if (name in NEEDED || (name.startsWith("xl/worksheets/") && name.endsWith(".xml"))) {
                        val bytes = zis.readBytes()
                        total += bytes.size
                        if (total > MAX_BYTES) error("Файл .xlsx слишком большой")
                        files[name] = bytes
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        if (files.isEmpty()) error("Файл не похож на .xlsx (пустой ZIP-контейнер)")
        return files
    }

    private fun resolveMetaSheetPath(files: Map<String, ByteArray>): String {
        val wbXml = files["xl/workbook.xml"]?.toString(Charsets.UTF_8)
            ?: error("В файле .xlsx отсутствует xl/workbook.xml")
        val wbDoc = parseXml(wbXml)
        val sheets = wbDoc.getElementsByTagName("sheet")
        var relId: String? = null
        for (i in 0 until sheets.length) {
            val el = sheets.item(i) as Element
            val name = el.getAttribute("name").trim()
            if (name == META_SHEET || name.startsWith(META_SHEET)) {
                relId = readRelId(el)
                break
            }
        }
        if (relId.isNullOrBlank()) error("В книге нет служебного листа $META_SHEET")

        val relsXml = files["xl/_rels/workbook.xml.rels"]?.toString(Charsets.UTF_8)
            ?: error("В файле .xlsx отсутствуют связи книги")
        val relsDoc = parseXml(relsXml)
        val rels = relsDoc.getElementsByTagName("Relationship")
        for (i in 0 until rels.length) {
            val el = rels.item(i) as Element
            if (el.getAttribute("Id") == relId) {
                val target = el.getAttribute("Target").replace('\\', '/')
                return when {
                    target.startsWith("/") -> target.removePrefix("/")
                    target.startsWith("xl/") -> target
                    else -> "xl/$target"
                }
            }
        }
        error("Не удалось определить путь листа $META_SHEET")
    }

    private fun readRelId(el: Element): String? {
        val attrs = el.attributes
        for (i in 0 until attrs.length) {
            val a = attrs.item(i)
            val name = a.nodeName
            if (name == "r:id" || name.endsWith(":id")) return a.nodeValue
        }
        return null
    }

    // ---------- XML ----------
    private fun parseXml(xml: String): Document {
        val dbf = DocumentBuilderFactory.newInstance()
        dbf.isNamespaceAware = false
        runCatching { dbf.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { dbf.setFeature(javax.xml.XMLConstants.FEATURE_SECURE_PROCESSING, true) }
        return dbf.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    }

    private fun parseSharedStrings(xml: String?): List<String> {
        if (xml == null) return emptyList()
        val doc = parseXml(xml)
        val sis = doc.getElementsByTagName("si")
        val list = ArrayList<String>(sis.length)
        for (i in 0 until sis.length) {
            val si = sis.item(i) as Element
            val ts = si.getElementsByTagName("t")
            val sb = StringBuilder()
            for (j in 0 until ts.length) sb.append(ts.item(j).textContent ?: "")
            list.add(sb.toString())
        }
        return list
    }

    private fun parseSheetRows(sheetXml: String, shared: List<String>): List<Map<Int, String>> {
        val doc = parseXml(sheetXml)
        val rows = doc.getElementsByTagName("row")
        val result = ArrayList<Map<Int, String>>(rows.length)
        for (r in 0 until rows.length) {
            val rowEl = rows.item(r) as Element
            val map = LinkedHashMap<Int, String>()
            val cells = rowEl.getElementsByTagName("c")
            for (c in 0 until cells.length) {
                val cell = cells.item(c) as Element
                val col = columnIndex(cell.getAttribute("r"))
                if (col < 0) continue
                val type = cell.getAttribute("t")
                val v = childText(cell, "v")
                val value = when (type) {
                    "s" -> shared.getOrNull(v?.trim()?.toIntOrNull() ?: -1) ?: ""
                    "inlineStr" -> inlineText(cell) ?: ""
                    "str" -> v ?: ""
                    else -> v ?: inlineText(cell) ?: ""
                }
                if (value.isNotEmpty()) map[col] = value.trim()
            }
            result.add(map)
        }
        return result
    }

    private fun childText(el: Element, tag: String): String? {
        val nodes = el.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n is Element && n.tagName == tag) return n.textContent
        }
        return null
    }

    private fun inlineText(cell: Element): String? {
        val nodes = cell.childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n is Element && n.tagName == "is") {
                val ts = (n as Element).getElementsByTagName("t")
                val sb = StringBuilder()
                for (j in 0 until ts.length) sb.append(ts.item(j).textContent ?: "")
                return sb.toString()
            }
        }
        return null
    }

    private fun columnIndex(ref: String): Int {
        if (ref.isEmpty()) return -1
        var idx = 0
        var i = 0
        while (i < ref.length && ref[i].isLetter()) {
            idx = idx * 26 + (ref[i].uppercaseChar() - 'A' + 1)
            i++
        }
        return if (i == 0) -1 else idx - 1
    }

    // ---------- Модель ----------
    private data class DayInfo(
        val weekOverride: Int?,
        val classCountOverride: Int?,
        val customClasses: List<String>?
    )

    private fun buildImport(rows: List<Map<Int, String>>): ImportedXlsx {
        var groupName = ""
        val studentSubgroups = LinkedHashMap<String, String>()
        val headerIdx = rows.indexOfFirst { it[0] == "TYPE" }
        if (headerIdx < 0) error("Лист $META_SHEET повреждён: нет строки заголовка TYPE")

        for (i in 0 until headerIdx) {
            val row = rows[i]
            when (row[0]) {
                "GROUP" -> groupName = row[1].orEmpty()
                "SUBGROUPS" -> row[1].orEmpty().split(";").forEach { pair ->
                    val eq = pair.lastIndexOf('=')
                    if (eq > 0) {
                        val key = pair.substring(0, eq).trim()
                        val value = pair.substring(eq + 1).trim()
                        if (key.isNotEmpty() && value.isNotEmpty()) studentSubgroups[key] = value
                    }
                }
            }
        }

        val days = LinkedHashMap<String, DayInfo>()
        val marksByDate = LinkedHashMap<String, MutableMap<String, StudentDayMark>>()
        val keys = LinkedHashSet<String>()

        for (i in headerIdx + 1 until rows.size) {
            val row = rows[i]
            when (row[0]) {
                "GROUP" -> groupName = row[1].orEmpty()
                "DAY" -> {
                    val date = row[1].orEmpty()
                    if (!ISO_DATE.matches(date)) continue
                    val custom = row[4] == "1"
                    val subjects = row[5].orEmpty()
                        .split("|")
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    days[date] = DayInfo(
                        weekOverride = row[2]?.toIntOrNull(),
                        classCountOverride = if (custom) null else row[3]?.toIntOrNull(),
                        customClasses = if (custom) subjects else null
                    )
                }
                "MARK" -> {
                    val date = row[1].orEmpty()
                    val key = row[6].orEmpty()
                    if (!ISO_DATE.matches(date) || key.isEmpty()) continue
                    if (!days.containsKey(date)) days[date] = DayInfo(null, null, null)
                    val digits = row[9].orEmpty()
                    marksByDate.getOrPut(date) { LinkedHashMap() }[key] = StudentDayMark(
                        marks = digits.map { it == '1' || it == '2' },
                        reason = row[10]?.takeIf { it.isNotEmpty() },
                        late = digits.map { it == '2' }
                    )
                    keys += key
                }
            }
        }

        val records = days.keys.sorted().map { date ->
            val info = days.getValue(date)
            DailyAttendanceRecord(
                date = date,
                weekOverride = info.weekOverride,
                classCountOverride = info.classCountOverride,
                customClasses = info.customClasses,
                studentMarks = marksByDate[date].orEmpty()
            )
        }

        return ImportedXlsx(
            records = records,
            groupName = groupName,
            dates = records.map { it.date },
            studentCount = keys.size,
            studentSubgroups = studentSubgroups
        )
    }
}