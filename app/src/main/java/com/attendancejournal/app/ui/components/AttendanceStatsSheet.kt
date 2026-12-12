package com.attendancejournal.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.domain.StatsCalculator
import com.attendancejournal.app.domain.StatsSortMode
import com.attendancejournal.app.ui.theme.JournalColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AttendanceStatsSheet(
    config: JournalConfig,
    selectedDateIso: String,
    hasClassesOnSelectedDate: Boolean,
    onRecordSelectedDay: () -> Unit,
    onResetStats: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var sortMode by remember { mutableStateOf(StatsSortMode.LIST_ORDER) }
    var showResetConfirm by remember { mutableStateOf(false) }

    val summary = remember(config, sortMode) {
        StatsCalculator.buildSummary(config, sortMode)
    }
    val alreadyRecordedToday = summary.lastSessionDate == selectedDateIso

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = JournalColors.Surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(
                    WindowInsets.safeDrawing.only(
                        WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal
                    )
                )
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
                        text = "Накопительная статистика",
                        style = MaterialTheme.typography.titleMedium,
                        color = JournalColors.TextPrimary
                    )
                    Text(
                        text = buildString {
                            append("Учтено занятий: ${summary.trackedSessions}")
                            append(" • Средний %: ${summary.averagePercent}%")
                            if (summary.lastSessionDate.isNotBlank()) {
                                append(" • Посл.: ${summary.lastSessionDate}")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = JournalColors.TextSecondary
                    )
                }

                TextButton(
                    onClick = { showResetConfirm = true },
                    enabled = summary.trackedSessions > 0
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteSweep,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (summary.trackedSessions > 0) JournalColors.Absent else JournalColors.TextSecondary.copy(alpha = 0.4f)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Сбросить",
                        fontSize = 12.sp,
                        color = if (summary.trackedSessions > 0) JournalColors.Absent else JournalColors.TextSecondary.copy(alpha = 0.4f)
                    )
                }
            }

            Button(
                onClick = onRecordSelectedDay,
                enabled = hasClassesOnSelectedDate && !alreadyRecordedToday,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                if (alreadyRecordedToday) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("День $selectedDateIso уже учтён", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                } else if (!hasClassesOnSelectedDate) {
                    Text("На $selectedDateIso нет пар для учёта", fontSize = 13.sp)
                } else {
                    Text("Учёсть день $selectedDateIso в статистику", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val options = listOf(
                    StatsSortMode.LIST_ORDER to "Список",
                    StatsSortMode.ALPHABETICAL to "А–Я",
                    StatsSortMode.PERCENT_ASC to "Ниже %",
                    StatsSortMode.ABSENCES_DESC to "Пропуски"
                )
                options.forEach { (mode, label) ->
                    FilterChip(
                        selected = sortMode == mode,
                        onClick = { sortMode = mode },
                        label = { Text(label, fontSize = 11.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JournalColors.AccentSoft,
                            selectedLabelColor = JournalColors.Accent
                        )
                    )
                }
            }

            HorizontalDivider(color = JournalColors.Border)

            if (summary.rows.isEmpty()) {
                Text(
                    text = "Список студентов пуст.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JournalColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(summary.rows, key = { it.index }) { row ->
                        val ratio = if (row.total > 0) (row.attendancePercent / 100.0).toFloat().coerceIn(0f, 1f) else 1f
                        val barColor = when {
                            row.attendancePercent >= 85.0 -> JournalColors.Present
                            row.attendancePercent >= 65.0 -> JournalColors.Accent
                            else -> JournalColors.Absent
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = JournalColors.SurfaceElevated,
                            border = BorderStroke(1.dp, JournalColors.Border),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "${row.index + 1}. ${row.name}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = JournalColors.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${row.attendancePercent}%",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = barColor
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = "Был: ${row.present} • ОП: ${row.late} • Уваж.: ${row.excused} • Неуваж.: ${row.unexcused}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        color = JournalColors.TextSecondary
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(JournalColors.Border)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(ratio)
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(barColor)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
                border = BorderStroke(1.dp, JournalColors.Border)
            ) {
                Text("Закрыть", color = JournalColors.TextPrimary)
            }
        }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = JournalColors.Surface,
            title = { Text("Сбросить статистику?", color = JournalColors.TextPrimary) },
            text = {
                Text(
                    "Счётчики присутствия и пропусков по всем студентам обнулятся (под новый семестр).",
                    color = JournalColors.TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetStats()
                        showResetConfirm = false
                    }
                ) {
                    Text("Сбросить", color = JournalColors.Absent, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) {
                    Text("Отмена", color = JournalColors.TextSecondary)
                }
            }
        )
    }
}
