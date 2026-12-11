package com.attendancejournal.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.attendancejournal.app.data.model.SubgroupMode
import com.attendancejournal.app.ui.theme.JournalColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DayClassesEditorSheet(
    classes: List<String>,
    classModes: List<SubgroupMode>,
    uniquePresetClasses: List<String>,
    isCustomEdited: Boolean,
    isHoliday: Boolean,
    onAddClass: (String) -> Unit,
    onUpdateClass: (Int, String) -> Unit,
    onRemoveClass: (Int) -> Unit,
    onMoveClass: (Int, Int) -> Unit,
    onSetClassMode: (Int, SubgroupMode) -> Unit,
    onSelectClass: (Int) -> Unit,
    onResetToSchedule: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var editingIndex by remember { mutableIntStateOf(-1) }
    var useStructuredMode by remember { mutableStateOf(true) }

    var freeFormText by remember { mutableStateOf("") }
    var timeText by remember { mutableStateOf("") }
    var subjectText by remember { mutableStateOf("") }
    var typeText by remember { mutableStateOf("ПР") }
    var roomText by remember { mutableStateOf("") }
    var teacherText by remember { mutableStateOf("") }
    var quickFilter by remember { mutableStateOf("") }

    fun resetForm() {
        editingIndex = -1
        freeFormText = ""
        timeText = ""
        subjectText = ""
        typeText = "ПР"
        roomText = ""
        teacherText = ""
    }

    fun startEdit(index: Int, rawValue: String) {
        editingIndex = index
        useStructuredMode = false
        freeFormText = rawValue
    }

    fun buildComposedClass(): String {
        return if (useStructuredMode) {
            listOf(timeText, subjectText, typeText, roomText, teacherText)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .joinToString(" ")
        } else {
            freeFormText.trim()
        }
    }

    val composedPreview = buildComposedClass()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = JournalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Пары на выбранный день",
                        style = MaterialTheme.typography.titleMedium,
                        color = JournalColors.TextPrimary
                    )
                    if (isHoliday) {
                        Text(
                            text = "Выходной день (можно добавить пары вручную)",
                            style = MaterialTheme.typography.bodySmall,
                            color = JournalColors.Accent
                        )
                    }
                }
                if (isCustomEdited) {
                    TextButton(onClick = {
                        onResetToSchedule()
                        resetForm()
                    }) {
                        Icon(
                            imageVector = Icons.Rounded.RestartAlt,
                            contentDescription = null,
                            tint = JournalColors.Accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Сбросить", color = JournalColors.Accent, fontSize = 12.sp)
                    }
                }
            }

            if (classes.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = JournalColors.SurfaceElevated,
                    border = BorderStroke(1.dp, JournalColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Список пар пуст. Добавьте пару вручную или выберите из расписания ниже.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JournalColors.TextSecondary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    classes.forEachIndexed { idx, title ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (editingIndex == idx) {
                                JournalColors.AccentSoft
                            } else {
                                JournalColors.SurfaceElevated
                            },
                            border = BorderStroke(
                                1.dp,
                                if (editingIndex == idx) JournalColors.Accent else JournalColors.Border
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onSelectClass(idx) }
                                    .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}. $title",
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 12.sp,
                                    color = JournalColors.TextPrimary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onMoveClass(idx, -1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowUpward,
                                        contentDescription = "Вверх",
                                        tint = if (idx > 0) JournalColors.TextPrimary else JournalColors.TextSecondary.copy(alpha = 0.3f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveClass(idx, 1) },
                                    enabled = idx < classes.lastIndex,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ArrowDownward,
                                        contentDescription = "Вниз",
                                        tint = if (idx < classes.lastIndex) JournalColors.TextPrimary else JournalColors.TextSecondary.copy(alpha = 0.3f),
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { startEdit(idx, title) },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Редактировать",
                                        tint = JournalColors.Accent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        if (editingIndex == idx) resetForm()
                                        onRemoveClass(idx)
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Удалить",
                                        tint = JournalColors.Absent,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            ClassModeChips(
                                current = classModes.getOrNull(idx) ?: SubgroupMode.ALL,
                                onSelect = { mode -> onSetClassMode(idx, mode) }
                            )
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = JournalColors.Border)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (editingIndex >= 0) "Редактирование пары #${editingIndex + 1}" else "Добавить пару",
                    style = MaterialTheme.typography.titleSmall,
                    color = JournalColors.TextPrimary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(
                        selected = useStructuredMode,
                        onClick = { useStructuredMode = true },
                        label = { Text("По полям", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JournalColors.AccentSoft,
                            selectedLabelColor = JournalColors.Accent
                        )
                    )
                    FilterChip(
                        selected = !useStructuredMode,
                        onClick = { useStructuredMode = false },
                        label = { Text("Свободно", fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JournalColors.AccentSoft,
                            selectedLabelColor = JournalColors.Accent
                        )
                    )
                }
            }

            if (useStructuredMode) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = timeText,
                        onValueChange = { timeText = it },
                        label = { Text("Время") },
                        placeholder = { Text("9:40") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = roomText,
                        onValueChange = { roomText = it },
                        label = { Text("Аудитория") },
                        placeholder = { Text("101") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = subjectText,
                    onValueChange = { subjectText = it },
                    label = { Text("Предмет") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    listOf("ПР", "ЛБ", "ЛК").forEach { kind ->
                        FilterChip(
                            selected = typeText == kind,
                            onClick = { typeText = kind },
                            label = { Text(kind, fontSize = 11.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = JournalColors.AccentSoft,
                                selectedLabelColor = JournalColors.Accent
                            )
                        )
                    }
                    OutlinedTextField(
                        value = teacherText,
                        onValueChange = { teacherText = it },
                        label = { Text("Преподаватель") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                OutlinedTextField(
                    value = freeFormText,
                    onValueChange = { freeFormText = it },
                    label = { Text("Название / описание пары") },
                    placeholder = { Text("9:40 Предмет ПР 101 Иванов И.И.") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (editingIndex >= 0) {
                    OutlinedButton(
                        onClick = { resetForm() },
                        border = BorderStroke(1.dp, JournalColors.Border),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Отмена", color = JournalColors.TextPrimary)
                    }
                }
                Button(
                    onClick = {
                        if (composedPreview.isNotEmpty()) {
                            if (editingIndex >= 0) {
                                onUpdateClass(editingIndex, composedPreview)
                            } else {
                                onAddClass(composedPreview)
                            }
                            resetForm()
                        }
                    },
                    enabled = composedPreview.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (editingIndex >= 0) Icons.Rounded.Check else Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (editingIndex >= 0) "Применить" else "Добавить пару",
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (uniquePresetClasses.isNotEmpty()) {
                HorizontalDivider(color = JournalColors.Border)
                Text(
                    text = "Быстрая подстановка из расписания (тап — добавить)",
                    style = MaterialTheme.typography.bodySmall,
                    color = JournalColors.TextSecondary
                )
                OutlinedTextField(
                    value = quickFilter,
                    onValueChange = { quickFilter = it },
                    label = { Text("Фильтр по предметам") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                val filtered = remember(uniquePresetClasses, quickFilter) {
                    val q = quickFilter.trim()
                    if (q.isEmpty()) uniquePresetClasses else uniquePresetClasses.filter { it.contains(q, ignoreCase = true) }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    filtered.forEach { presetItem ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = JournalColors.SurfaceElevated,
                            border = BorderStroke(1.dp, JournalColors.Border),
                            modifier = Modifier.clickable {
                                if (editingIndex >= 0) {
                                    onUpdateClass(editingIndex, presetItem)
                                    resetForm()
                                } else {
                                    onAddClass(presetItem)
                                }
                            }
                        ) {
                            Text(
                                text = presetItem,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = JournalColors.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ClassModeChips(
    current: SubgroupMode,
    onSelect: (SubgroupMode) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 10.dp, end = 4.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = "Группы:", fontSize = 11.sp, color = JournalColors.TextSecondary)
        listOf(
            SubgroupMode.ALL to "Обе",
            SubgroupMode.GROUP_A to "А",
            SubgroupMode.GROUP_B to "Б"
        ).forEach { (mode, label) ->
            FilterChip(
                selected = current == mode,
                onClick = { onSelect(mode) },
                label = { Text(label, fontSize = 11.sp) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = JournalColors.AccentSoft,
                    selectedLabelColor = JournalColors.Accent
                )
            )
        }
    }
}
