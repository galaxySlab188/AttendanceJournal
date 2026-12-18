package com.attendancejournal.app.ui.screens

import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.AnimatedPane
import androidx.compose.material3.adaptive.layout.ListDetailPaneScaffold
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation.rememberListDetailPaneScaffoldNavigator
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.attendancejournal.app.data.model.ExportMode
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.Subgroup
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.data.model.toRussianShortName
import com.attendancejournal.app.domain.ScheduleCalculator
import com.attendancejournal.app.domain.excel.ImportedXlsx
import com.attendancejournal.app.ui.components.AttendanceStatsSheet
import com.attendancejournal.app.ui.components.DayClassesEditorSheet
import com.attendancejournal.app.ui.state.JournalController
import com.attendancejournal.app.ui.theme.JournalColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

private data class IndexedStudent(
    val globalNum: Int,
    val subgroupIndex: Int,
    val subgroupName: String,
    val studentName: String
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun AttendanceScreen(controller: JournalController) {
    val config = controller.config
    val selectedDate = controller.selectedDate
    val record = controller.record
    val daySchedule = controller.daySchedule
    val exportMode = controller.exportMode
    val subgroupFilter = controller.subgroupFilter

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val context = LocalContext.current

    var showDatePicker by remember { mutableStateOf(false) }
    var showWeekMenu by remember { mutableStateOf(false) }
    var showPreviewDialog by remember { mutableStateOf(false) }
    var showClassesEditor by remember { mutableStateOf(false) }
    var showStatsSheet by remember { mutableStateOf(false) }
    var showExcelDialog by remember { mutableStateOf(false) }

    var pendingImport by remember { mutableStateOf<ImportedXlsx?>(null) }

    val xlsxExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            controller.exportMultiDay(uri)
                .onSuccess { scope.launch { snackbarHostState.showSnackbar("Сводка за период сохранена") } }
                .onFailure { err -> scope.launch { snackbarHostState.showSnackbar("Ошибка экспорта: ${err.message}") } }
        }
    }

    val xlsxImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            controller.previewXlsxImport(uri)
                .onSuccess { pendingImport = it }
                .onFailure { err -> scope.launch { snackbarHostState.showSnackbar("Ошибка импорта .xlsx: ${err.message}") } }
        }
    }

    val excelSaveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        )
    ) { uri ->
        if (uri != null) {
            controller.exportExcel(uri)
                .onSuccess {
                    scope.launch { snackbarHostState.showSnackbar("Ведомость .xlsx сохранена") }
                }
                .onFailure { err ->
                    scope.launch { snackbarHostState.showSnackbar("Ошибка Excel: ${err.message}") }
                }
        }
    }

    fun shareExcelViaSheet() {
        controller.createShareableExcelUri()
            .onSuccess { uri ->
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(sendIntent, "Отправить ведомость (.xlsx)"))
            }
            .onFailure { err ->
                scope.launch { snackbarHostState.showSnackbar("Ошибка экспорта Excel: ${err.message}") }
            }
    }

    val dateFormatter = remember { DateTimeFormatter.ofPattern("dd.MM.yyyy") }
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val scaffoldDirective = calculatePaneScaffoldDirective(adaptiveInfo)
    val navigator = rememberListDetailPaneScaffoldNavigator<Any>(
        scaffoldDirective = scaffoldDirective
    )
    val isTwoPane = navigator.scaffoldDirective.maxHorizontalPartitions > 1

    BackHandler(enabled = navigator.canNavigateBack()) {
        scope.launch {
            navigator.navigateBack()
        }
    }

    val flatSubgroups = remember(config.subgroups) {
        var counter = 0
        config.subgroups.mapIndexed { sgIndex, sg ->
            val items = sg.students.map { name ->
                counter += 1
                IndexedStudent(
                    globalNum = counter,
                    subgroupIndex = sgIndex,
                    subgroupName = sg.name,
                    studentName = name
                )
            }
            Triple(sgIndex, sg.name, items)
        }
    }

    val visibleSubgroups = remember(flatSubgroups, config, subgroupFilter) {
        flatSubgroups.mapNotNull { (sgIndex, sgName, students) ->
            val filtered = students.filter { st ->
                config.matchesFilter(st.subgroupIndex, st.studentName, subgroupFilter)
            }
            if (filtered.isEmpty()) null else Triple(sgIndex, sgName, filtered)
        }
    }
    val totalStudents = visibleSubgroups.sumOf { it.third.size }
    val classCount = daySchedule.classes.size
    val presentCount = remember(visibleSubgroups, record, classCount, daySchedule.classModes) {
        visibleSubgroups.sumOf { (_, _, students) ->
            students.count { st ->
                val mark = ScheduleCalculator.resolveStudentMark(
                    record = record,
                    subgroupIndex = st.subgroupIndex,
                    studentName = st.studentName,
                    classCount = classCount
                )
                val relevant = ScheduleCalculator.relevantClassIndices(
                    classModes = daySchedule.classModes,
                    classCount = classCount,
                    subgroup = config.subgroupOf(st.subgroupIndex, st.studentName)
                )
                relevant.all { mark.marks.getOrNull(it) != false }
            }
        }
    }
    val uniquePresetClasses = remember(config.schedule) {
        ScheduleCalculator.allUniqueClasses(config)
    }

    val validUntilFormatted = remember(config.validUntil) {
        config.validUntil?.let { raw ->
            ScheduleCalculator.parseDateOrNull(raw)?.format(dateFormatter) ?: raw
        }
    }

    val subtitleText = remember(controller.isPersonal, validUntilFormatted, config.holidays) {
        buildString {
            append(if (controller.isPersonal) "Личный журнал" else "Универсальный журнал")
            if (validUntilFormatted != null) {
                append(" • стабильно до $validUntilFormatted")
                if (config.holidays.contains("2026-12-31")) {
                    append(" (31.12 — вых.)")
                }
            }
        }
    }

    val livePreviewText = controller.buildFormattedJournal()

    fun copyJournalToClipboard() {
        scope.launch {
            clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("journal", livePreviewText)))
            snackbarHostState.showSnackbar("Журнал скопирован в буфер обмена")
        }
    }

    Scaffold(
        containerColor = JournalColors.Background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Surface(
                color = JournalColors.Surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(
                            WindowInsets.safeDrawing.only(
                                WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                            )
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = config.groupName.ifBlank { "Журнал посещаемости" },
                                style = MaterialTheme.typography.titleMedium,
                                color = JournalColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.bodySmall,
                                color = JournalColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { showStatsSheet = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.BarChart,
                                    contentDescription = "Статистика",
                                    tint = JournalColors.Accent
                                )
                            }
                            if (!isTwoPane) {
                                IconButton(onClick = { showPreviewDialog = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Visibility,
                                        contentDescription = "Превью текста",
                                        tint = JournalColors.TextSecondary
                                    )
                                }
                            }
                            if (!controller.isPersonal) {
                                IconButton(onClick = { controller.openSettings() }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Settings,
                                        contentDescription = "Настройки",
                                        tint = JournalColors.Accent
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = JournalColors.SurfaceElevated,
                                border = BorderStroke(1.dp, JournalColors.Border)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = { controller.stepDate(-1) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                            contentDescription = "Предыдущий день",
                                            tint = JournalColors.TextPrimary
                                        )
                                    }

                                    Row(
                                        modifier = Modifier
                                            .clickable { showDatePicker = true }
                                            .padding(horizontal = 8.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CalendarMonth,
                                            contentDescription = null,
                                            tint = JournalColors.Accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "${selectedDate.dayOfWeek.toRussianShortName()}, ${selectedDate.format(dateFormatter)}",
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = JournalColors.TextPrimary
                                        )
                                    }

                                    IconButton(
                                        onClick = { controller.stepDate(1) },
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                            contentDescription = "Следующий день",
                                            tint = JournalColors.TextPrimary
                                        )
                                    }
                                }
                            }

                            if (selectedDate != LocalDate.now()) {
                                Spacer(modifier = Modifier.width(6.dp))
                                TextButton(
                                    onClick = { controller.selectDate(LocalDate.now()) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("Сегодня", fontSize = 12.sp, color = JournalColors.Accent)
                                }
                            }
                        }

                        Box {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (daySchedule.isWeekOverridden) {
                                    JournalColors.AccentSoft
                                } else {
                                    JournalColors.SurfaceElevated
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (daySchedule.isWeekOverridden) JournalColors.Accent else JournalColors.Border
                                ),
                                modifier = Modifier.clickable { showWeekMenu = true }
                            ) {
                                Text(
                                    text = buildString {
                                        append("Нед ${daySchedule.activeWeekNumber}/${config.cycleLength}")
                                        if (daySchedule.isWeekOverridden) append(" *")
                                    },
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (daySchedule.isWeekOverridden) {
                                        JournalColors.Accent
                                    } else {
                                        JournalColors.TextPrimary
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showWeekMenu,
                                onDismissRequest = { showWeekMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Авто (${daySchedule.autoWeekNumber} нед.)") },
                                    onClick = {
                                        controller.setWeekOverride(null)
                                        showWeekMenu = false
                                    }
                                )
                                (1..config.cycleLength.coerceAtLeast(1)).forEach { weekNum ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "$weekNum неделя (разово)",
                                                color = if (weekNum == daySchedule.activeWeekNumber) {
                                                    JournalColors.Accent
                                                } else {
                                                    JournalColors.TextPrimary
                                                }
                                            )
                                        },
                                        onClick = {
                                            controller.setWeekOverride(weekNum)
                                            showWeekMenu = false
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            if (!isTwoPane) {
                Surface(
                    color = JournalColors.Surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(
                                WindowInsets.safeDrawing.only(
                                    WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                                )
                            )
                    ) {
                        HorizontalDivider(color = JournalColors.Border)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Присутствуют: $presentCount/$totalStudents",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = JournalColors.TextPrimary
                                )
                                Text(
                                    text = "Пропуски: ${(totalStudents - presentCount).coerceAtLeast(0)}",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    color = if (totalStudents - presentCount > 0) {
                                        JournalColors.Accent
                                    } else {
                                        JournalColors.TextSecondary
                                    }
                                )
                            }

                            OutlinedButton(
                                onClick = { showExcelDialog = true },
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, JournalColors.Border),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GridOn,
                                    contentDescription = "Экспорт в Excel (.xlsx)",
                                    tint = JournalColors.Present,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(".xlsx", color = JournalColors.TextPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }

                            Button(
                                onClick = { copyJournalToClipboard() },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Скопировать", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        ListDetailPaneScaffold(
            directive = navigator.scaffoldDirective,
            value = navigator.scaffoldValue,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        if (isTwoPane) {
                            WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom
                        } else {
                            WindowInsetsSides.Horizontal
                        }
                    )
                ),
            listPane = {
                AnimatedPane {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useTwoColumnsForStudents = maxWidth >= 560.dp

                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            item(key = "subgroup_filter") {
                                SubgroupFilterSwitch(
                                    selected = subgroupFilter,
                                    onSelect = { controller.applySubgroupFilter(it) }
                                )
                            }

                            item(key = "classes_card") {
                                ClassesSummaryCard(
                                    classes = daySchedule.classes,
                                    isHoliday = daySchedule.isHoliday,
                                    isCustomEdited = daySchedule.isCustomEdited,
                                    onOpenEditor = { showClassesEditor = true }
                                )
                            }

                            item(key = "export_mode_row") {
                                ExportControlsBlock(
                                    exportMode = exportMode,
                                    isPersonal = controller.isPersonal,
                                    personalIncludeDate = controller.personalIncludeDate,
                                    onSelectExportMode = { controller.setExportModeValue(it) },
                                    onTogglePersonalIncludeDate = { controller.setPersonalIncludeDateValue(it) }
                                )
                            }

                            item(key = "data_transfer") {
                                DataTransferBlock(
                                    onExportMultiDay = {
                                        xlsxExportLauncher.launch(controller.multiDayExportFileName())
                                    },
                                    onImportXlsx = {
                                        xlsxImportLauncher.launch(
                                            arrayOf(
                                                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                                "application/vnd.ms-excel",
                                                "*/*"
                                            )
                                        )
                                    }
                                )
                            }

                            item(key = "auto_commit") {
                                AutoCommitBlock(
                                    enabled = controller.autoCommitEnabled,
                                    lastAt = controller.lastAutoCommitAt,
                                    onToggle = { controller.setAutoCommitEnabledValue(it) }
                                )
                            }

                            item(key = "palette") {
                                PaletteBlock(
                                    useDynamicColor = controller.useDynamicColor,
                                    onToggle = { controller.setUseDynamicColorValue(it) }
                                )
                            }

                            if (totalStudents == 0) {
                                item(key = "empty_students") {
                                    EmptyStudentsCard()
                                }
                            } else {
                                visibleSubgroups.forEach { (sgIndex, sgName, students) ->
                                    if (sgName.isNotBlank() && students.isNotEmpty()) {
                                        item(key = "sg_header_$sgIndex") {
                                            Text(
                                                text = sgName,
                                                fontFamily = FontFamily.Monospace,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = JournalColors.Accent,
                                                modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                            )
                                        }
                                    }

                                    if (useTwoColumnsForStudents) {
                                        val pairs = students.chunked(2)
                                        itemsIndexed(
                                            items = pairs,
                                            key = { rowIdx, _ -> "sg_${sgIndex}_row_$rowIdx" }
                                        ) { _, rowPair ->
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                rowPair.forEach { student ->
                                                    val mark = ScheduleCalculator.resolveStudentMark(
                                                        record = record,
                                                        subgroupIndex = student.subgroupIndex,
                                                        studentName = student.studentName,
                                                        classCount = classCount
                                                    )
                                                    val subgroup = config.subgroupOf(student.subgroupIndex, student.studentName)
                                                    val visibleClassIndices = ScheduleCalculator.relevantClassIndices(
                                                        classModes = daySchedule.classModes,
                                                        classCount = classCount,
                                                        subgroup = subgroup
                                                    )
                                                    Box(modifier = Modifier.weight(1f)) {
                                                        StudentAttendanceCard(
                                                            student = student,
                                                            mark = mark,
                                                            visibleClassIndices = visibleClassIndices,
                                                            config = config,
                                                            subgroup = subgroup,
                                                            onCycleSubgroup = {
                                                                controller.cycleStudentSubgroup(
                                                                    student.subgroupIndex,
                                                                    student.studentName
                                                                )
                                                            },
                                                            onToggleWholeDay = {
                                                                controller.toggleStudentWholeDay(
                                                                    student.subgroupIndex,
                                                                    student.studentName
                                                                )
                                                            },
                                                            onToggleClass = { classIndex ->
                                                                controller.cycleStudentClassStatus(
                                                                    student.subgroupIndex,
                                                                    student.studentName,
                                                                    classIndex
                                                                )
                                                            },
                                                            onCycleReason = {
                                                                controller.cycleStudentReason(
                                                                    student.subgroupIndex,
                                                                    student.studentName
                                                                )
                                                            }
                                                        )
                                                    }
                                                }
                                                if (rowPair.size == 1) {
                                                    Spacer(modifier = Modifier.weight(1f))
                                                }
                                            }
                                        }
                                    } else {
                                        itemsIndexed(
                                            items = students,
                                            key = { _, item -> "${item.subgroupIndex}:${item.globalNum}:${item.studentName}" }
                                        ) { _, student ->
                                            val mark = ScheduleCalculator.resolveStudentMark(
                                                record = record,
                                                subgroupIndex = student.subgroupIndex,
                                                studentName = student.studentName,
                                                classCount = classCount
                                            )
                                            val subgroup = config.subgroupOf(student.subgroupIndex, student.studentName)
                                            val visibleClassIndices = ScheduleCalculator.relevantClassIndices(
                                                classModes = daySchedule.classModes,
                                                classCount = classCount,
                                                subgroup = subgroup
                                            )
                                            StudentAttendanceCard(
                                                student = student,
                                                mark = mark,
                                                visibleClassIndices = visibleClassIndices,
                                                config = config,
                                                subgroup = subgroup,
                                                onCycleSubgroup = {
                                                    controller.cycleStudentSubgroup(
                                                        student.subgroupIndex,
                                                        student.studentName
                                                    )
                                                },
                                                onToggleWholeDay = {
                                                    controller.toggleStudentWholeDay(
                                                        student.subgroupIndex,
                                                        student.studentName
                                                    )
                                                },
                                                onToggleClass = { classIndex ->
                                                    controller.cycleStudentClassStatus(
                                                        student.subgroupIndex,
                                                        student.studentName,
                                                        classIndex
                                                    )
                                                },
                                                onCycleReason = {
                                                    controller.cycleStudentReason(
                                                        student.subgroupIndex,
                                                        student.studentName
                                                    )
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            },
            detailPane = {
                AnimatedPane {
                    LivePreviewDetailPane(
                        previewText = livePreviewText,
                        presentCount = presentCount,
                        totalStudents = totalStudents,
                        onCopy = { copyJournalToClipboard() },
                        onOpenExcel = { showExcelDialog = true }
                    )
                }
            }
        )
    }

    if (showClassesEditor) {
        DayClassesEditorSheet(
            classes = daySchedule.classes,
            classModes = daySchedule.classModes,
            uniquePresetClasses = uniquePresetClasses,
            isCustomEdited = daySchedule.isCustomEdited,
            isHoliday = daySchedule.isHoliday,
            onAddClass = { controller.addDayClass(it) },
            onUpdateClass = { idx, value -> controller.updateDayClass(idx, value) },
            onRemoveClass = { controller.removeDayClass(it) },
            onMoveClass = { idx, dir -> controller.moveDayClass(idx, dir) },
            onSetClassMode = { idx, mode -> controller.setSelectedDayClassMode(idx, mode) },
            onSelectClass = { idx -> controller.selectClassFilter(idx) },
            onResetToSchedule = { controller.resetDayClassesToSchedule() },
            onDismiss = { showClassesEditor = false }
        )
    }

    if (showDatePicker) {
        val initialMillis = selectedDate.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis)
                                .atZone(ZoneOffset.UTC)
                                .toLocalDate()
                            controller.selectDate(picked)
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Выбрать", color = JournalColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Отмена", color = JournalColors.TextSecondary)
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showStatsSheet) {
        AttendanceStatsSheet(
            config = config,
            selectedDateIso = selectedDate.toString(),
            hasClassesOnSelectedDate = classCount > 0,
            onRecordSelectedDay = {
                val res = controller.recordSelectedDayIntoStats()
                scope.launch { snackbarHostState.showSnackbar(res.message) }
            },
            onResetStats = {
                controller.resetCumulativeStats()
                scope.launch { snackbarHostState.showSnackbar("Статистика сброшена") }
            },
            onDismiss = { showStatsSheet = false }
        )
    }

    if (showExcelDialog) {
        AlertDialog(
            onDismissRequest = { showExcelDialog = false },
            containerColor = JournalColors.Surface,
            title = {
                Text(
                    text = "Экспорт в Excel (.xlsx)",
                    color = JournalColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = "Файл: ${controller.suggestExcelFileName()}\nСформировано автономным OOXML-движком (без внешних библиотек).",
                    color = JournalColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showExcelDialog = false
                        excelSaveLauncher.launch(controller.suggestExcelFileName())
                    }
                ) {
                    Text("Сохранить (.xlsx)", color = JournalColors.Accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showExcelDialog = false
                        shareExcelViaSheet()
                    }
                ) {
                    Text("Поделиться", color = JournalColors.TextPrimary)
                }
            }
        )
    }

    val importPreview = pendingImport
    if (importPreview != null) {
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            containerColor = JournalColors.Surface,
            title = {
                Text(
                    text = "Импорт из .xlsx",
                    color = JournalColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Text(
                    text = buildString {
                        append("Найдено дней: ").append(importPreview.dates.size)
                        append("\nСтудентов в файле: ").append(importPreview.studentCount)
                        if (importPreview.dates.isNotEmpty()) {
                            append("\nПериод: ").append(importPreview.dates.first())
                                .append(" — ").append(importPreview.dates.last())
                        }
                        append("\n\n«Дополнить» объединит отметки с текущим журналом.")
                        append("\n«Перезаписать» заменит совпадающие дни.")
                        append("\n\nСтатистика пересчитается автоматически.")
                    },
                    color = JournalColors.TextSecondary,
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val imp = importPreview
                    pendingImport = null
                    controller.applyXlsxImport(imp, merge = true)
                        .onSuccess { n -> scope.launch { snackbarHostState.showSnackbar("Импортировано дней: $n") } }
                        .onFailure { err -> scope.launch { snackbarHostState.showSnackbar("Ошибка импорта: ${err.message}") } }
                }) {
                    Text("Дополнить", color = JournalColors.Accent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val imp = importPreview
                        pendingImport = null
                        controller.applyXlsxImport(imp, merge = false)
                            .onSuccess { n -> scope.launch { snackbarHostState.showSnackbar("Перезаписано дней: $n") } }
                            .onFailure { err -> scope.launch { snackbarHostState.showSnackbar("Ошибка импорта: ${err.message}") } }
                    }) {
                        Text("Перезаписать", color = JournalColors.TextPrimary)
                    }
                    TextButton(onClick = { pendingImport = null }) {
                        Text("Отмена", color = JournalColors.TextSecondary)
                    }
                }
            }
        )
    }

    if (showPreviewDialog) {
        AlertDialog(
            onDismissRequest = { showPreviewDialog = false },
            containerColor = JournalColors.Surface,
            title = {
                Text(
                    text = "Превью текста",
                    color = JournalColors.TextPrimary,
                    style = MaterialTheme.typography.titleMedium
                )
            },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = livePreviewText.ifBlank { "(Пусто)" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = JournalColors.TextPrimary
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPreviewDialog = false
                        copyJournalToClipboard()
                    }
                ) {
                    Text("Скопировать", color = JournalColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPreviewDialog = false }) {
                    Text("Закрыть", color = JournalColors.TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ClassesSummaryCard(
    classes: List<String>,
    isHoliday: Boolean,
    isCustomEdited: Boolean,
    onOpenEditor: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JournalColors.Surface,
        border = BorderStroke(
            1.dp,
            if (isHoliday) JournalColors.Accent.copy(alpha = 0.6f) else JournalColors.Border
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenEditor)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Пары (${classes.size})",
                        style = MaterialTheme.typography.titleSmall,
                        color = JournalColors.TextPrimary
                    )
                    if (isHoliday) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = JournalColors.AccentSoft,
                            border = BorderStroke(1.dp, JournalColors.Accent)
                        ) {
                            Text(
                                text = "Выходной",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = JournalColors.Accent,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                        }
                    } else if (isCustomEdited) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = JournalColors.SurfaceElevated,
                            border = BorderStroke(1.dp, JournalColors.Border)
                        ) {
                            Text(
                                text = "Изменено",
                                fontSize = 11.sp,
                                color = JournalColors.Accent,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = JournalColors.SurfaceElevated,
                    border = BorderStroke(1.dp, JournalColors.Border),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenEditor)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Редактировать пары",
                            tint = JournalColors.Accent,
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = "Изменить",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = JournalColors.TextPrimary
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            if (classes.isEmpty()) {
                Text(
                    text = if (isHoliday) {
                        "Выходной день — пар нет. Нажмите «Изменить», чтобы добавить пары вручную."
                    } else {
                        "На этот день пар нет. Нажмите «Изменить», если была замена."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = JournalColors.TextSecondary
                )
            } else {
                classes.forEachIndexed { idx, className ->
                    Text(
                        text = "${idx + 1}. $className",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = JournalColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(vertical = 1.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ExportControlsBlock(
    exportMode: ExportMode,
    isPersonal: Boolean,
    personalIncludeDate: Boolean,
    onSelectExportMode: (ExportMode) -> Unit,
    onTogglePersonalIncludeDate: (Boolean) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = exportMode == ExportMode.FULL,
                onClick = { onSelectExportMode(ExportMode.FULL) },
                label = { Text("Полный список", fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = JournalColors.AccentSoft,
                    selectedLabelColor = JournalColors.Accent,
                    containerColor = JournalColors.Surface,
                    labelColor = JournalColors.TextSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = exportMode == ExportMode.FULL,
                    borderColor = JournalColors.Border,
                    selectedBorderColor = JournalColors.Accent
                )
            )
            FilterChip(
                selected = exportMode == ExportMode.ABSENT_ONLY,
                onClick = { onSelectExportMode(ExportMode.ABSENT_ONLY) },
                label = { Text("Только с пропусками", fontSize = 12.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = JournalColors.AccentSoft,
                    selectedLabelColor = JournalColors.Accent,
                    containerColor = JournalColors.Surface,
                    labelColor = JournalColors.TextSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = exportMode == ExportMode.ABSENT_ONLY,
                    borderColor = JournalColors.Border,
                    selectedBorderColor = JournalColors.Accent
                )
            )
        }

        if (isPersonal) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = JournalColors.Surface,
                border = BorderStroke(1.dp, JournalColors.Border),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onTogglePersonalIncludeDate(!personalIncludeDate) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Дата в тексте",
                        style = MaterialTheme.typography.bodyMedium,
                        color = JournalColors.TextPrimary
                    )
                    Switch(
                        checked = personalIncludeDate,
                        onCheckedChange = onTogglePersonalIncludeDate,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = JournalColors.Accent
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun PaletteBlock(
    useDynamicColor: Boolean,
    onToggle: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Системная палитра Material You",
                    color = JournalColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = if (useDynamicColor) {
                        "Палитра берётся из системы (Android 12+)"
                    } else {
                        "Фирменный акцент #FF6B00"
                    },
                    color = JournalColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = useDynamicColor,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = JournalColors.Accent
                )
            )
        }
    }
}

@Composable
private fun DataTransferBlock(
    onExportMultiDay: () -> Unit,
    onImportXlsx: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Обмен .xlsx (AJ_META_V1)",
                style = MaterialTheme.typography.bodySmall,
                color = JournalColors.TextSecondary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onExportMultiDay,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, JournalColors.Border),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(
                        "Экспорт за период",
                        color = JournalColors.TextPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                OutlinedButton(
                    onClick = onImportXlsx,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, JournalColors.Accent),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp)
                ) {
                    Text(
                        "Импорт .xlsx",
                        color = JournalColors.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoCommitBlock(
    enabled: Boolean,
    lastAt: String?,
    onToggle: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Автозачёт дня в статистику в 23:00",
                    color = JournalColors.TextPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium
                )
                Text(
                    text = lastAt?.let {
                        "Последний автозачёт: ${it.replace('T', ' ').take(16)}"
                    } ?: "Автозачёт ещё не выполнялся",
                    color = JournalColors.TextSecondary,
                    fontSize = 11.sp
                )
            }
            Switch(
                checked = enabled,
                onCheckedChange = onToggle,
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = JournalColors.Accent
                )
            )
        }
    }
}

@Composable
private fun SubgroupFilterSwitch(
    selected: SubgroupMode,
    onSelect: (SubgroupMode) -> Unit
) {
    val segments = listOf(
        SubgroupMode.ALL to "ОБЕ ГРУППЫ",
        SubgroupMode.GROUP_A to "ГРУППА А",
        SubgroupMode.GROUP_B to "ГРУППА Б"
    )
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            segments.forEach { (mode, label) ->
                val active = mode == selected
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) JournalColors.AccentSoft else JournalColors.SurfaceElevated,
                    border = BorderStroke(1.dp, if (active) JournalColors.Accent else JournalColors.Border),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onSelect(mode) }
                ) {
                    Text(
                        text = label,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (active) JournalColors.Accent else JournalColors.TextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyStudentsCard() {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Список студентов пуст",
                style = MaterialTheme.typography.titleMedium,
                color = JournalColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Откройте настройки, чтобы добавить подгруппы и студентов.",
                style = MaterialTheme.typography.bodySmall,
                color = JournalColors.TextSecondary
            )
        }
    }
}

@Composable
private fun StudentAttendanceCard(
    student: IndexedStudent,
    mark: StudentDayMark,
    visibleClassIndices: List<Int>,
    config: JournalConfig,
    subgroup: Subgroup,
    onCycleSubgroup: () -> Unit,
    onToggleWholeDay: () -> Unit,
    onToggleClass: (Int) -> Unit,
    onCycleReason: () -> Unit
) {
    val hasAbsence = visibleClassIndices.any { idx -> mark.marks.getOrNull(idx) == false }
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = JournalColors.Surface,
        border = BorderStroke(
            1.dp,
            if (hasAbsence) JournalColors.Absent.copy(alpha = 0.45f) else JournalColors.Border
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(enabled = visibleClassIndices.isNotEmpty(), onClick = onToggleWholeDay)
                    .padding(vertical = 4.dp, horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = student.globalNum.toString().padStart(2, ' '),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    color = JournalColors.TextSecondary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = student.studentName,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = JournalColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (visibleClassIndices.isNotEmpty()) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    visibleClassIndices.forEach { idx ->
                        val status = ScheduleCalculator.statusOf(mark, idx)
                        val symbol = when (status) {
                            ScheduleCalculator.ClassStatus.PRESENT -> config.presentSymbol
                            ScheduleCalculator.ClassStatus.LATE -> config.lateSymbol
                            ScheduleCalculator.ClassStatus.ABSENT -> config.absentSymbol
                        }
                        val fg = when (status) {
                            ScheduleCalculator.ClassStatus.PRESENT -> JournalColors.Present
                            ScheduleCalculator.ClassStatus.LATE -> JournalColors.Accent
                            ScheduleCalculator.ClassStatus.ABSENT -> JournalColors.Absent
                        }
                        val cellBg = when (status) {
                            ScheduleCalculator.ClassStatus.PRESENT -> JournalColors.PresentBg
                            ScheduleCalculator.ClassStatus.LATE -> JournalColors.AccentSoft
                            ScheduleCalculator.ClassStatus.ABSENT -> JournalColors.AbsentBg
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(cellBg)
                                .clickable { onToggleClass(idx) }
                                .padding(horizontal = 9.dp, vertical = 5.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = symbol,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = fg
                            )
                        }
                    }
                }
            }

            if (hasAbsence) {
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = JournalColors.AccentSoft,
                    border = BorderStroke(1.dp, JournalColors.Accent),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onCycleReason)
                ) {
                    Text(
                        text = mark.reason?.takeIf { it.isNotBlank() } ?: "—",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = JournalColors.Accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(6.dp))
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = if (subgroup == Subgroup.NONE) JournalColors.SurfaceElevated else JournalColors.AccentSoft,
                border = BorderStroke(
                    1.dp,
                    if (subgroup == Subgroup.NONE) JournalColors.Border else JournalColors.Accent
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable(onClick = onCycleSubgroup)
            ) {
                Text(
                    text = when (subgroup) {
                        Subgroup.NONE -> "—"
                        Subgroup.GROUP_A -> "А"
                        Subgroup.GROUP_B -> "Б"
                    },
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (subgroup == Subgroup.NONE) JournalColors.TextSecondary else JournalColors.Accent,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun LivePreviewDetailPane(
    previewText: String,
    presentCount: Int,
    totalStudents: Int,
    onCopy: () -> Unit,
    onOpenExcel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 12.dp, bottom = 12.dp, end = 16.dp, start = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = JournalColors.Surface,
            border = BorderStroke(1.dp, JournalColors.Border),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Живое превью",
                        style = MaterialTheme.typography.labelMedium,
                        color = JournalColors.Accent
                    )
                    Text(
                        text = "Присутствуют: $presentCount/$totalStudents",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = JournalColors.TextSecondary
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                HorizontalDivider(color = JournalColors.Border)
                Spacer(modifier = Modifier.height(10.dp))
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = previewText.ifBlank { "(Пусто)" },
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = JournalColors.TextPrimary
                    )
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onOpenExcel,
                modifier = Modifier.height(48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, JournalColors.Border)
            ) {
                Icon(
                    imageVector = Icons.Rounded.GridOn,
                    contentDescription = null,
                    tint = JournalColors.Present,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text("Excel (.xlsx)", color = JournalColors.TextPrimary, fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = onCopy,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Скопировать журнал", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
