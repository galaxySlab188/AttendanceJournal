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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.attendancejournal.app.data.model.JournalConfig
import com.attendancejournal.app.data.storage.JournalRepository
import com.attendancejournal.app.ui.screens.AttendanceScreen
import com.attendancejournal.app.ui.screens.OnboardingScreen
import com.attendancejournal.app.ui.screens.SettingsScreen
import com.attendancejournal.app.ui.state.AppScreen
import com.attendancejournal.app.ui.state.JournalController
import com.attendancejournal.app.ui.theme.AttendanceJournalTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        setContent {
            AttendanceJournalTheme {
                val context = LocalContext.current
                val controller = remember {
                    JournalController(JournalRepository(context.applicationContext))
                }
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
            }
        }
    }
}
