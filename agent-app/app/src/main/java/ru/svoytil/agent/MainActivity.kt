package ru.svoytil.agent

import android.Manifest
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import ru.svoytil.agent.ui.CalendarScreen
import ru.svoytil.agent.ui.ContactsScreen
import ru.svoytil.agent.ui.ContentApprovalScreen
import ru.svoytil.agent.ui.HomeScreen
import ru.svoytil.agent.ui.NewsScreen
import ru.svoytil.agent.ui.SearchScreen
import ru.svoytil.agent.ui.VoiceScreen
import ru.svoytil.agent.widget.CalendarWidget
import ru.svoytil.agent.widget.ListWidget

class MainActivity : FragmentActivity() {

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
        // edge-to-edge: контент рисуется под системными панелями, под навигацией — тёмный фон
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val tokenStore = (application as App).tokenStore
        val initialEventId = intent.getLongExtra("event_id", -1L)
        val initialOpenDay = intent.getStringExtra("open_day")
        ThemeState.dark = ThemePrefs.isDark(this)
        setContent {
            AppTheme {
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
                            Manifest.permission.CALL_PHONE,
                        )
                    )
                }

                var showUpdateDialog by remember { mutableStateOf(false) }
                var updateProgress by remember { mutableIntStateOf(-1) }
                val scope = rememberCoroutineScope()

                // Проверка обновления APK с сервера
                LaunchedEffect(Unit) {
                    if (AppUpdater.isUpdateAvailable()) {
                        showUpdateDialog = true
                    }
                }

                Box(Modifier.fillMaxSize().background(Color(0xFF1C1B1F))) {
                    Image(
                        painter = painterResource(R.drawable.app_background),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                    )

                    HomeScreen(tokenStore, openEventId = initialEventId, openDay = initialOpenDay)

                    if (showUpdateDialog) {
                    AlertDialog(
                        onDismissRequest = { showUpdateDialog = false },
                        title = { Text("Доступно обновление") },
                        text = {
                            Column {
                                Text("На сервере новая версия приложения. Скачать и установить?")
                                if (updateProgress >= 0) {
                                    Spacer(Modifier.height(10.dp))
                                    LinearProgressIndicator(
                                        progress = { updateProgress / 100f },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Скачивание… $updateProgress%",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = updateProgress < 0,
                                onClick = {
                                    scope.launch {
                                        updateProgress = 0
                                        try {
                                            AppUpdater.downloadAndInstall(this@MainActivity) { p ->
                                                updateProgress = p
                                            }
                                        } catch (e: Exception) {
                                            updateProgress = -1
                                            Toast.makeText(
                                                this@MainActivity,
                                                "Ошибка обновления: ${e.message}",
                                                Toast.LENGTH_LONG,
                                            ).show()
                                        }
                                    }
                                },
                            ) { Text(if (updateProgress >= 0) "Загрузка…" else "Обновить") }
                        },
                        dismissButton = {
                            TextButton(onClick = { showUpdateDialog = false; updateProgress = -1 }) { Text("Позже") }
                        },
                    )
                }
                }
            }
        }
    }
}
