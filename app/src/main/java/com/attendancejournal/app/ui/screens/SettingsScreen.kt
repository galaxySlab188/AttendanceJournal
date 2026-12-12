package com.attendancejournal.app.ui.screens

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.attendancejournal.app.data.model.DailyAttendanceRecord
import com.attendancejournal.app.data.model.ExportFormatConfig
import com.attendancejournal.app.data.model.ExportMode
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.model.StudentDayMark
import com.attendancejournal.app.data.model.SubgroupConfig
import com.attendancejournal.app.data.model.WeekSchedule
import com.attendancejournal.app.data.model.toRussianName
import com.attendancejournal.app.domain.DemoDataFactory
import com.attendancejournal.app.domain.JournalFormatter
import com.attendancejournal.app.domain.ScheduleCalculator
import com.attendancejournal.app.ui.theme.JournalColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private enum class SettingsTab(val title: String) {
    GROUP("Группа"),
    CRITERIA("Критерии"),
    SCHEDULE("Расписание"),
    FORMAT("Разметка"),
    JSON("Импорт / Экспорт")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    initialConfig: JournalConfig,
    useDynamicColor: Boolean = false,
    onToggleDynamicColor: (Boolean) -> Unit = {},
    onSave: (JournalConfig) -> Unit,
    onBack: () -> Unit,
    onExportJson: (JournalConfig) -> Unit,
    onImportJson: () -> Unit
) {
    var draft by remember(initialConfig) { mutableStateOf(initialConfig.normalized()) }
    var selectedTab by remember { mutableStateOf(SettingsTab.GROUP) }
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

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
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Назад",
                                    tint = JournalColors.TextPrimary
                                )
                            }
                            Text(
                                text = "Настройки",
                                style = MaterialTheme.typography.titleMedium,
                                color = JournalColors.TextPrimary
                            )
                        }

                        Button(
                            onClick = {
                                val normalized = draft.normalized()
                                onSave(normalized)
                                draft = normalized
                                scope.launch {
                                    snackbarHostState.showSnackbar("Настройки сохранены")
                                }
                            },
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("Сохранить", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }

                    PrimaryScrollableTabRow(
                        selectedTabIndex = selectedTab.ordinal,
                        containerColor = JournalColors.Surface,
                        contentColor = JournalColors.Accent,
                        edgePadding = 12.dp
                    ) {
                        SettingsTab.entries.forEach { tab ->
                            Tab(
                                selected = selectedTab == tab,
                                onClick = { selectedTab = tab },
                                text = {
                                    Text(
                                        text = tab.title,
                                        fontSize = 13.sp,
                                        color = if (selectedTab == tab) {
                                            JournalColors.Accent
                                        } else {
                                            JournalColors.TextSecondary
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                    )
                )
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (selectedTab) {
                SettingsTab.GROUP -> GroupSettingsTab(
                    config = draft,
                    onChange = { draft = it }
                )

                SettingsTab.CRITERIA -> CriteriaSettingsTab(
                    config = draft,
                    onChange = { draft = it }
                )

                SettingsTab.SCHEDULE -> ScheduleSettingsTab(
                    config = draft,
                    onChange = { draft = it }
                )

                SettingsTab.FORMAT -> FormatSettingsTab(
                    config = draft,
                    useDynamicColor = useDynamicColor,
                    onToggleDynamicColor = onToggleDynamicColor,
                    onChange = { draft = it }
                )

                SettingsTab.JSON -> JsonSettingsTab(
                    config = draft,
                    onExport = { onExportJson(draft.normalized()) },
                    onImport = onImportJson,
                    onLoadDemo = {
                        draft = DemoDataFactory.createDemoConfig()
                        onSave(draft)
                        scope.launch { snackbarHostState.showSnackbar("Демо-данные загружены") }
                    },
                    onResetEmpty = {
                        draft = DemoDataFactory.createEmptyTemplate()
                        onSave(draft)
                        scope.launch { snackbarHostState.showSnackbar("Загружен пустой шаблон") }
                    }
                )
            }
        }
    }
}

@Composable
private fun GroupSettingsTab(
    config: JournalConfig,
    onChange: (JournalConfig) -> Unit
) {
    OutlinedTextField(
        value = config.groupName,
        onValueChange = { onChange(config.copy(groupName = it)) },
        label = { Text("Название группы") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    config.subgroups.forEachIndexed { index, subgroup ->
        var studentsText by remember(config.subgroups.size, index) {
            mutableStateOf(subgroup.students.joinToString("\n"))
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = JournalColors.Surface,
            border = BorderStroke(1.dp, JournalColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = subgroup.name,
                        onValueChange = { newName ->
                            val updated = config.subgroups.toMutableList().apply {
                                this[index] = subgroup.copy(name = newName)
                            }
                            onChange(config.copy(subgroups = updated))
                        },
                        label = { Text("Подгруппа ${index + 1}") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    IconButton(
                        onClick = {
                            val updated = config.subgroups.toMutableList().apply { removeAt(index) }
                            onChange(config.copy(subgroups = updated))
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Удалить подгруппу",
                            tint = JournalColors.Absent
                        )
                    }
                }

                OutlinedTextField(
                    value = studentsText,
                    onValueChange = { text ->
                        studentsText = text
                        val parsed = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
                        val updated = config.subgroups.toMutableList().apply {
                            this[index] = subgroup.copy(students = parsed)
                        }
                        onChange(config.copy(subgroups = updated))
                    },
                    label = { Text("Студенты (по одному в строке)") },
                    minLines = 4,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    OutlinedButton(
        onClick = {
            val nextIndex = config.subgroups.size + 1
            val updated = config.subgroups + SubgroupConfig(
                name = "ПОДГРУППА $nextIndex",
                students = emptyList()
            )
            onChange(config.copy(subgroups = updated))
        },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, JournalColors.Accent)
    ) {
        Icon(Icons.Rounded.Add, contentDescription = null, tint = JournalColors.Accent)
        Spacer(modifier = Modifier.width(6.dp))
        Text("Добавить подгруппу", color = JournalColors.Accent)
    }
}

@Composable
private fun CriteriaSettingsTab(
    config: JournalConfig,
    onChange: (JournalConfig) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = config.presentSymbol,
            onValueChange = { onChange(config.copy(presentSymbol = it.take(3))) },
            label = { Text("Присутствие") },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = config.absentSymbol,
            onValueChange = { onChange(config.copy(absentSymbol = it.take(3))) },
            label = { Text("Отсутствие") },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
        OutlinedTextField(
            value = config.lateSymbol,
            onValueChange = { onChange(config.copy(lateSymbol = it.take(3))) },
            label = { Text("Опоздание (ОП)") },
            singleLine = true,
            modifier = Modifier.weight(1f)
        )
    }

    var reasonsText by remember {
        mutableStateOf(config.reasons.joinToString("\n"))
    }

    OutlinedTextField(
        value = reasonsText,
        onValueChange = { raw ->
            reasonsText = raw
            val parsed = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
            onChange(config.copy(reasons = parsed))
        },
        label = { Text("Причины пропуска (по одной в строке)") },
        supportingText = { Text("Переключаются по кругу: 1 → 2 → 3 → пусто") },
        minLines = 3,
        maxLines = 8,
        modifier = Modifier.fillMaxWidth()
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScheduleSettingsTab(
    config: JournalConfig,
    onChange: (JournalConfig) -> Unit
) {
    var selectedWeek by remember(config.cycleLength) {
        mutableIntStateOf(1)
    }
    if (selectedWeek > config.cycleLength) {
        selectedWeek = config.cycleLength.coerceAtLeast(1)
    }
    var showRefDatePicker by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Цикл недель",
                style = MaterialTheme.typography.titleSmall,
                color = JournalColors.TextPrimary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Опорный понедельник", style = MaterialTheme.typography.bodySmall, color = JournalColors.TextSecondary)
                    Text(
                        text = config.referenceMonday,
                        fontFamily = FontFamily.Monospace,
                        color = JournalColors.TextPrimary
                    )
                }
                OutlinedButton(
                    onClick = { showRefDatePicker = true },
                    border = BorderStroke(1.dp, JournalColors.Border)
                ) {
                    Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp), tint = JournalColors.Accent)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Выбрать", color = JournalColors.TextPrimary, fontSize = 12.sp)
                }
            }

            StepperRow(
                label = "Недель в цикле (N)",
                value = config.cycleLength,
                onDecrease = {
                    val nextCycle = (config.cycleLength - 1).coerceAtLeast(1)
                    onChange(config.copy(cycleLength = nextCycle).normalized())
                },
                onIncrease = {
                    val nextCycle = (config.cycleLength + 1).coerceAtMost(12)
                    onChange(config.copy(cycleLength = nextCycle).normalized())
                }
            )

            StepperRow(
                label = "Номер опорной недели",
                value = config.referenceWeekNumber,
                onDecrease = {
                    val nextRef = (config.referenceWeekNumber - 1).coerceAtLeast(1)
                    onChange(config.copy(referenceWeekNumber = nextRef))
                },
                onIncrease = {
                    val nextRef = (config.referenceWeekNumber + 1).coerceAtMost(config.cycleLength.coerceAtLeast(1))
                    onChange(config.copy(referenceWeekNumber = nextRef))
                }
            )

            OutlinedTextField(
                value = config.validUntil.orEmpty(),
                onValueChange = { raw ->
                    onChange(config.copy(validUntil = raw.trim().takeIf { it.isNotEmpty() }))
                },
                label = { Text("Актуально до (YYYY-MM-DD, опционально)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            var holidaysText by remember {
                mutableStateOf(config.holidays.joinToString("\n"))
            }
            OutlinedTextField(
                value = holidaysText,
                onValueChange = { raw ->
                    holidaysText = raw
                    val parsed = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
                    onChange(config.copy(holidays = parsed))
                },
                label = { Text("Выходные / праздники (YYYY-MM-DD, по строке)") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        (1..config.cycleLength.coerceAtLeast(1)).forEach { weekNum ->
            FilterChip(
                selected = selectedWeek == weekNum,
                onClick = { selectedWeek = weekNum },
                label = { Text("Неделя $weekNum") },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = JournalColors.AccentSoft,
                    selectedLabelColor = JournalColors.Accent,
                    containerColor = JournalColors.Surface,
                    labelColor = JournalColors.TextSecondary
                ),
                border = FilterChipDefaults.filterChipBorder(
                    enabled = true,
                    selected = selectedWeek == weekNum,
                    borderColor = JournalColors.Border,
                    selectedBorderColor = JournalColors.Accent
                )
            )
        }
    }

    val weekSchedule = config.schedule.firstOrNull { it.weekNumber == selectedWeek }
        ?: WeekSchedule(weekNumber = selectedWeek)

    JournalConfig.WORK_DAYS.forEach { day ->
        val classesList = weekSchedule.days[day.name].orEmpty()
        var dayText by remember(selectedWeek, day.name) {
            mutableStateOf(classesList.joinToString("\n"))
        }

        OutlinedTextField(
            value = dayText,
            onValueChange = { raw ->
                dayText = raw
                val parsed = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
                val updatedDays = weekSchedule.days.toMutableMap().apply {
                    this[day.name] = parsed
                }
                val updatedSchedule = config.schedule.toMutableList()
                val idx = updatedSchedule.indexOfFirst { it.weekNumber == selectedWeek }
                val nextWeek = WeekSchedule(weekNumber = selectedWeek, days = updatedDays)
                if (idx >= 0) updatedSchedule[idx] = nextWeek else updatedSchedule += nextWeek
                onChange(config.copy(schedule = updatedSchedule))
            },
            label = { Text("${day.toRussianName()} (по паре в строке)") },
            minLines = 2,
            maxLines = 8,
            modifier = Modifier.fillMaxWidth()
        )
    }

    if (showRefDatePicker) {
        val currentRef = ScheduleCalculator.parseDateOrDefault(config.referenceMonday)
        val pickerState = rememberDatePickerState(
            initialSelectedDateMillis = currentRef.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        )
        DatePickerDialog(
            onDismissRequest = { showRefDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        pickerState.selectedDateMillis?.let { millis ->
                            val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                            onChange(config.copy(referenceMonday = picked.toString()))
                        }
                        showRefDatePicker = false
                    }
                ) {
                    Text("Выбрать", color = JournalColors.Accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRefDatePicker = false }) {
                    Text("Отмена", color = JournalColors.TextSecondary)
                }
            }
        ) {
            DatePicker(state = pickerState)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatSettingsTab(
    config: JournalConfig,
    useDynamicColor: Boolean,
    onToggleDynamicColor: (Boolean) -> Unit,
    onChange: (JournalConfig) -> Unit
) {
    val fmt = config.exportFormat

    // WHY: Переключатель Material You скрывается на Android 8–11 (API 26–30),
    // так как системные динамические цвета доступны только начиная с Android 12 (API 31).
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = JournalColors.Surface,
            border = BorderStroke(1.dp, JournalColors.Border),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("Оформление (Android 12+)", style = MaterialTheme.typography.titleSmall, color = JournalColors.TextPrimary)
                Spacer(modifier = Modifier.height(6.dp))
                FormatSwitchRow(
                    title = "Динамические цвета (Material You)",
                    checked = useDynamicColor,
                    onCheckedChange = onToggleDynamicColor
                )
            }
        }
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text("Шапка и структура", style = MaterialTheme.typography.titleSmall, color = JournalColors.TextPrimary)
            Spacer(modifier = Modifier.height(6.dp))
            FormatSwitchRow("День недели", fmt.includeDayOfWeek) {
                onChange(config.copy(exportFormat = fmt.copy(includeDayOfWeek = it)))
            }
            FormatSwitchRow("Дата", fmt.includeDate) {
                onChange(config.copy(exportFormat = fmt.copy(includeDate = it)))
            }
            FormatSwitchRow("Номер недели", fmt.includeWeekNumber) {
                onChange(config.copy(exportFormat = fmt.copy(includeWeekNumber = it)))
            }
            FormatSwitchRow("Список пар", fmt.includeClassesList) {
                onChange(config.copy(exportFormat = fmt.copy(includeClassesList = it)))
            }
            FormatSwitchRow("Заголовки подгрупп", fmt.includeSubgroupHeaders) {
                onChange(config.copy(exportFormat = fmt.copy(includeSubgroupHeaders = it)))
            }
            FormatSwitchRow("Подвал (итоговая статистика)", fmt.includeFooterStats) {
                onChange(config.copy(exportFormat = fmt.copy(includeFooterStats = it)))
            }
        }
    }

    OutlinedTextField(
        value = fmt.studentLineTemplate,
        onValueChange = { onChange(config.copy(exportFormat = fmt.copy(studentLineTemplate = it))) },
        label = { Text("Шаблон строки студента") },
        supportingText = { Text("Скобки ({reason}) скрываются автоматически, если причины нет") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth()
    )

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        listOf("{num}", "{name}", "{marks}", "{reason}").forEach { tag ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = JournalColors.SurfaceElevated,
                border = BorderStroke(1.dp, JournalColors.Border),
                modifier = Modifier.clickable {
                    val separator = if (fmt.studentLineTemplate.isEmpty() || fmt.studentLineTemplate.endsWith(" ")) "" else " "
                    val insertion = if (tag == "{reason}") "($tag)" else tag
                    onChange(
                        config.copy(
                            exportFormat = fmt.copy(
                                studentLineTemplate = fmt.studentLineTemplate + separator + insertion
                            )
                        )
                    )
                }
            ) {
                Text(
                    text = tag,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    color = JournalColors.Accent,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        TextButton(
            onClick = {
                onChange(
                    config.copy(
                        exportFormat = ExportFormatConfig()
                    )
                )
            }
        ) {
            Text("Сбросить", fontSize = 12.sp, color = JournalColors.TextSecondary)
        }
    }

    val previewConfig = remember(config) {
        if (config.subgroups.sumOf { it.students.size } > 0) {
            config
        } else {
            config.copy(
                subgroups = listOf(
                    SubgroupConfig("ПОДГРУППА А", listOf("Иванов Иван", "Петрова Анна"))
                )
            )
        }
    }
    val previewDate = LocalDate.now()
    val previewRecord = remember(previewConfig, previewDate) {
        val sampleStudent = previewConfig.subgroups.firstOrNull()?.students?.getOrNull(1)
        val scheduled = ScheduleCalculator.effectiveClassesForDay(
            previewConfig,
            previewDate,
            DailyAttendanceRecord(previewDate.toString())
        )
        val sampleCount = scheduled.classes.size.coerceAtLeast(3)
        val marksMap = if (sampleStudent != null) {
            mapOf(
                ScheduleCalculator.studentKey(0, sampleStudent) to StudentDayMark(
                    marks = List(sampleCount) { false },
                    reason = previewConfig.reasons.firstOrNull() ?: "НЕУВ"
                )
            )
        } else {
            emptyMap()
        }
        DailyAttendanceRecord(
            date = previewDate.toString(),
            classCountOverride = sampleCount,
            studentMarks = marksMap
        )
    }

    val previewText = JournalFormatter.format(
        config = previewConfig,
        date = previewDate,
        record = previewRecord,
        exportMode = ExportMode.FULL
    )

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Accent.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Живое превью",
                style = MaterialTheme.typography.labelMedium,
                color = JournalColors.Accent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = previewText.ifBlank { "(Пусто)" },
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = JournalColors.TextPrimary
            )
        }
    }
}

@Composable
private fun JsonSettingsTab(
    config: JournalConfig,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onLoadDemo: () -> Unit,
    onResetEmpty: () -> Unit
) {
    Button(
        onClick = onExport,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        )
    ) {
        Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Экспортировать конфиг в .json", fontWeight = FontWeight.SemiBold)
    }

    OutlinedButton(
        onClick = onImport,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, JournalColors.Border)
    ) {
        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp), tint = JournalColors.Accent)
        Spacer(modifier = Modifier.width(8.dp))
        Text("Импортировать конфиг из .json", color = JournalColors.TextPrimary)
    }

    HorizontalDivider(color = JournalColors.Border)

    OutlinedButton(
        onClick = onLoadDemo,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, JournalColors.Border)
    ) {
        Text("Загрузить демо-данные", color = JournalColors.TextPrimary)
    }

    OutlinedButton(
        onClick = onResetEmpty,
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, JournalColors.Absent.copy(alpha = 0.6f))
    ) {
        Text("Сбросить к пустому шаблону", color = JournalColors.Absent)
    }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JournalColors.Surface,
        border = BorderStroke(1.dp, JournalColors.Border),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Сводка конфигурации",
                style = MaterialTheme.typography.titleSmall,
                color = JournalColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = buildString {
                    appendLine("Группа: ${config.groupName}")
                    appendLine("Подгрупп: ${config.subgroups.size}")
                    appendLine("Студентов: ${config.subgroups.sumOf { it.students.size }}")
                    appendLine("Цикл: ${config.cycleLength} нед., опорный Пн: ${config.referenceMonday}")
                }.trimEnd(),
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                color = JournalColors.TextSecondary
            )
        }
    }
}

@Composable
private fun StepperRow(
    label: String,
    value: Int,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = JournalColors.TextPrimary)
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onDecrease, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Remove, contentDescription = "Уменьшить", tint = JournalColors.TextPrimary)
            }
            Text(
                text = value.toString(),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                color = JournalColors.Accent,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            IconButton(onClick = onIncrease, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Rounded.Add, contentDescription = "Увеличить", tint = JournalColors.Accent)
            }
        }
    }
}

@Composable
private fun FormatSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, color = JournalColors.TextPrimary)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = JournalColors.Accent
            )
        )
    }
}
