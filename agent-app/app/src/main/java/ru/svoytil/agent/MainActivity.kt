package ru.svoytil.agent

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.svoytil.agent.ui.CalendarScreen
import ru.svoytil.agent.ui.ContentApprovalScreen
import ru.svoytil.agent.ui.NewsScreen
import ru.svoytil.agent.ui.VoiceScreen
import ru.svoytil.agent.widget.CalendarWidget
import ru.svoytil.agent.widget.ListWidget

class MainActivity : ComponentActivity() {

    override fun onResume() {
        super.onResume()
        // Обновляем виджеты при возврате в приложение (могли измениться события)
        CoroutineScope(Dispatchers.IO).launch {
            CalendarWidget().updateAll(this@MainActivity)
            ListWidget().updateAll(this@MainActivity)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tokenStore = (application as App).tokenStore
        setContent {
            MaterialTheme {
                // Запрашиваем разрешения при первом запуске
                val permissionLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) { }
                LaunchedEffect(Unit) {
                    permissionLauncher.launch(
                        arrayOf(
                            Manifest.permission.RECORD_AUDIO,
                            Manifest.permission.READ_CONTACTS,
                            Manifest.permission.POST_NOTIFICATIONS,
                        )
                    )
                }

                var tab by remember { mutableIntStateOf(0) }
                var voiceSeed by remember { mutableStateOf("") }
                var showUpdateDialog by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                // Проверка обновления APK с сервера
                LaunchedEffect(Unit) {
                    if (AppUpdater.isUpdateAvailable()) {
                        showUpdateDialog = true
                    }
                }

                Scaffold(
                    bottomBar = {
                        NavigationBar {
                            NavigationBarItem(
                                selected = tab == 0,
                                onClick = { tab = 0 },
                                icon = { Text("📋") },
                                label = { Text("Задачи") },
                            )
                            NavigationBarItem(
                                selected = tab == 1,
                                onClick = { tab = 1 },
                                icon = { Text("📅") },
                                label = { Text("Календарь") },
                            )
                            NavigationBarItem(
                                selected = tab == 2,
                                onClick = { tab = 2 },
                                icon = { Text("📰") },
                                label = { Text("Новости") },
                            )
                            NavigationBarItem(
                                selected = tab == 3,
                                onClick = { tab = 3 },
                                icon = { Text("🗂️") },
                                label = { Text("Контент") },
                            )
                        }
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        when (tab) {
                            0 -> VoiceScreen(tokenStore, seed = voiceSeed, onNewsCreated = { tab = 2 })
                            1 -> CalendarScreen(onCreate = { kind ->
                                voiceSeed = when (kind) {
                                    "task" -> "Создай задачу: "
                                    "birthday" -> "Добавь день рождения: "
                                    else -> "Создай мероприятие: "
                                }
                                tab = 0
                            })
                            2 -> NewsScreen()
                            3 -> ContentApprovalScreen()
                        }
                    }
                }

                if (showUpdateDialog) {
                    AlertDialog(
                        onDismissRequest = { showUpdateDialog = false },
                        title = { Text("Доступно обновление") },
                        text = { Text("На сервере новая версия приложения. Скачать и установить?") },
                        confirmButton = {
                            TextButton(onClick = {
                                showUpdateDialog = false
                                scope.launch {
                                    try {
                                        AppUpdater.downloadAndInstall(this@MainActivity)
                                    } catch (_: Exception) { }
                                }
                            }) { Text("Обновить") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showUpdateDialog = false }) { Text("Позже") }
                        },
                    )
                }
            }
        }
    }
}
