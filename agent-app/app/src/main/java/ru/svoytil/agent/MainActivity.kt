package ru.svoytil.agent

import android.Manifest
import android.os.Bundle
import android.widget.Toast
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
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.svoytil.agent.ui.CalendarScreen
import ru.svoytil.agent.ui.ContactsScreen
import ru.svoytil.agent.ui.ContentApprovalScreen
import ru.svoytil.agent.ui.NewsScreen
import ru.svoytil.agent.ui.SearchScreen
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
        val initialEventId = intent.getLongExtra("event_id", -1L)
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

                var tab by remember { mutableIntStateOf(if (initialEventId > 0) 1 else 0) }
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
                                label = { Text("Согласование", maxLines = 1, fontSize = 11.sp) },
                            )
                            NavigationBarItem(
                                selected = tab == 3,
                                onClick = { tab = 3 },
                                icon = { Text("🗂️") },
                                label = { Text("Контент") },
                            )
                            NavigationBarItem(
                                selected = tab == 4,
                                onClick = { tab = 4 },
                                icon = { Text("🔍") },
                                label = { Text("Поиск") },
                            )
                            NavigationBarItem(
                                selected = tab == 5,
                                onClick = { tab = 5 },
                                icon = { Text("👤") },
                                label = { Text("Контакты") },
                            )
                        }
                    },
                ) { padding ->
                    Box(Modifier.fillMaxSize().padding(padding)) {
                        when (tab) {
                            0 -> VoiceScreen(tokenStore, seed = voiceSeed, onNewsCreated = { tab = 2 })
                            1 -> CalendarScreen(openEventId = initialEventId)
                            2 -> NewsScreen()
                            3 -> ContentApprovalScreen()
                            4 -> SearchScreen()
                            5 -> ContactsScreen()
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
                                    } catch (e: Exception) {
                                        Toast.makeText(
                                            this@MainActivity,
                                            "Ошибка обновления: ${e.message}",
                                            Toast.LENGTH_LONG,
                                        ).show()
                                    }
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
