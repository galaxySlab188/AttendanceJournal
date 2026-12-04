package com.attendancejournal.app

import android.graphics.Color
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.storage.JournalRepository
import com.attendancejournal.app.ui.screens.AttendanceScreen
import com.attendancejournal.app.ui.screens.OnboardingScreen
import com.attendancejournal.app.ui.screens.SettingsScreen
import com.attendancejournal.app.ui.state.AppScreen
import com.attendancejournal.app.ui.state.JournalController
import com.attendancejournal.app.ui.theme.AttendanceJournalTheme
import com.attendancejournal.app.ui.theme.JournalColors

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            val context = LocalContext.current
            val controller = remember {
                JournalController(JournalRepository(context.applicationContext))
            }
            AttendanceJournalTheme(dynamicColor = controller.useDynamicColor) {
                var pendingExportConfig by remember { mutableStateOf<JournalConfig?>(null) }

                val exportLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.CreateDocument("application/json")
                ) { uri ->
                    val target = pendingExportConfig ?: controller.config
                    pendingExportConfig = null
                    if (uri != null) {
                        controller.exportConfig(uri, target)
                            .onSuccess {
                                Toast.makeText(context, "Конфиг экспортирован", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, "Ошибка экспорта: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                    }
                }

                val importLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.OpenDocument()
                ) { uri ->
                    if (uri != null) {
                        controller.importConfig(uri)
                            .onSuccess {
                                if (controller.currentScreen == AppScreen.ONBOARDING) {
                                    controller.closeSettings()
                                }
                                Toast.makeText(context, "Конфиг импортирован", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, "Ошибка импорта: ${err.message}", Toast.LENGTH_LONG).show()
                            }
                    }
                }

                val warning = controller.attendanceWarning
                LaunchedEffect(warning) {
                    if (warning != null) {
                        Toast.makeText(context, warning, Toast.LENGTH_LONG).show()
                        controller.dismissAttendanceWarning()
                    }
                }

                val loadError = controller.configLoadError
                if (loadError != null && controller.isPersonal) {
                    Scaffold(containerColor = JournalColors.Background) { padding ->
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(padding)
                                .padding(24.dp),
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = "Ошибка конфигурации",
                                style = MaterialTheme.typography.titleLarge,
                                color = JournalColors.Absent
                            )
                            Text(
                                text = loadError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = JournalColors.TextPrimary,
                                modifier = Modifier.padding(top = 12.dp)
                            )
                        }
                    }
                } else {
                    when (controller.currentScreen) {
                        AppScreen.ONBOARDING -> {
                            OnboardingScreen(
                                onLoadDemo = { controller.finishOnboardingWithDemo() },
                                onStartEmpty = { controller.finishOnboardingWithEmpty(openSettingsImmediately = true) },
                                onImportJson = { importLauncher.launch(arrayOf("application/json", "*/*")) }
                            )
                        }

                        AppScreen.ATTENDANCE -> {
                            AttendanceScreen(controller = controller)
                        }

                        AppScreen.SETTINGS -> {
                            BackHandler { controller.closeSettings() }
                            SettingsScreen(
                                initialConfig = controller.config,
                                useDynamicColor = controller.useDynamicColor,
                                onToggleDynamicColor = { controller.setUseDynamicColorValue(it) },
                                onSave = { updated -> controller.saveUpdatedConfig(updated) },
                                onBack = { controller.closeSettings() },
                                onExportJson = { configToExport ->
                                    pendingExportConfig = configToExport
                                    exportLauncher.launch("attendance-config.json")
                                },
                                onImportJson = {
                                    importLauncher.launch(arrayOf("application/json", "*/*"))
                                }
                            )
                        }
                    }

                    if (loadError != null && !controller.isPersonal) {
                        AlertDialog(
                            onDismissRequest = {},
                            containerColor = JournalColors.Surface,
                            title = {
                                Text(
                                    text = "Повреждён файл настроек",
                                    color = JournalColors.Absent
                                )
                            },
                            text = {
                                Text(
                                    text = loadError,
                                    color = JournalColors.TextPrimary
                                )
                            },
                            confirmButton = {
                                TextButton(
                                    onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }
                                ) {
                                    Text("Импортировать JSON", color = JournalColors.Accent)
                                }
                            },
                            dismissButton = {
                                TextButton(
                                    onClick = { controller.resolveCorruptedConfigWithEmptyTemplate() }
                                ) {
                                    Text("Сбросить на пустой", color = JournalColors.TextSecondary)
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
