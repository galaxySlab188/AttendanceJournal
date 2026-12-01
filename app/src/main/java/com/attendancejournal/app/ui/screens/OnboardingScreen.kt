package com.attendancejournal.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.attendancejournal.app.ui.theme.JournalColors

@Composable
fun OnboardingScreen(
    onLoadDemo: () -> Unit,
    onStartEmpty: () -> Unit,
    onImportJson: () -> Unit
) {
    Scaffold(
        containerColor = JournalColors.Background,
        contentWindowInsets = WindowInsets.safeDrawing
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = "ATTENDANCE JOURNAL",
                style = MaterialTheme.typography.labelMedium,
                color = JournalColors.Accent
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Журнал посещаемости",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = JournalColors.TextPrimary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Быстрая отметка студентов по парам, учёт подгрупп и плавающих недель с экспортом текста в один тап.",
                style = MaterialTheme.typography.bodyMedium,
                color = JournalColors.TextSecondary
            )

            Spacer(modifier = Modifier.height(24.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = JournalColors.Surface,
                border = BorderStroke(1.dp, JournalColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Формат вывода по умолчанию",
                        style = MaterialTheme.typography.bodySmall,
                        color = JournalColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "ПОДГРУППА А\n1 Абрамов Алексей +++\n2 Белова Ксения ---(УВ)",
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        color = JournalColors.TextPrimary
                    )
                }
            }

            Spacer(modifier = Modifier.height(28.dp))

            Button(
                onClick = onLoadDemo,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = JournalColors.Accent,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Загрузить демо-данные", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = onStartEmpty,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, JournalColors.Border)
            ) {
                Text("Начать с пустого шаблона", color = JournalColors.TextPrimary)
            }

            Spacer(modifier = Modifier.height(8.dp))

            TextButton(
                onClick = onImportJson,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Импортировать конфиг (.json)", color = JournalColors.Accent)
            }
        }
    }
}
