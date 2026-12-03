package ru.svoytil.agent.ui

import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.data.AgentCommandRequest
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.DeviceRegisterRequest
import ru.svoytil.agent.data.TokenStore
import ru.svoytil.agent.widget.CalendarWidget
import ru.svoytil.agent.widget.ListWidget
import java.util.Locale

/**
 * Главный экран: регистрация устройства (первый запуск) или голосовая команда.
 */
@Composable
fun VoiceScreen(tokenStore: TokenStore, seed: String = "", onNewsCreated: () -> Unit = {}) {
    var registered by remember { mutableStateOf(tokenStore.isRegistered) }
    var manualType by remember { mutableStateOf<String?>(null) }

    when {
        !registered -> RegistrationForm(
            tokenStore = tokenStore,
            onRegistered = { registered = true },
        )
        manualType != null -> ManualCreateScreen(
            type = manualType!!,
            onBack = { manualType = null },
            onNewsCreated = onNewsCreated,
        )
        else -> CommandPanel(seed, onManualCreate = { manualType = it })
    }
}

// ---------------------------------------------------------------------------
// Регистрация устройства
// ---------------------------------------------------------------------------
@Composable
private fun RegistrationForm(tokenStore: TokenStore, onRegistered: () -> Unit) {
    var name by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Первичная настройка", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Имя устройства") })
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Код регистрации") })
        error?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = {
                busy = true
                error = null
                scope.launch {
                    try {
                        val resp = withContext(Dispatchers.IO) {
                            ApiClient.api.register(DeviceRegisterRequest(name.trim(), code.trim()))
                        }
                        tokenStore.token = resp.token
                        onRegistered()
                    } catch (e: Exception) {
                        error = e.message ?: "Ошибка регистрации"
                    } finally {
                        busy = false
                    }
                }
            },
            enabled = !busy && name.isNotBlank() && code.isNotBlank(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text("Зарегистрировать")
        }
    }
}

// ---------------------------------------------------------------------------
// Голосовая команда
// ---------------------------------------------------------------------------
@Composable
private fun CommandPanel(seed: String = "", onManualCreate: (String) -> Unit) {
    var input by remember(seed) { mutableStateOf(seed) }
    var reply by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val results = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!results.isNullOrEmpty()) {
                // Добавляем распознанный текст к уже введённому (не затираем)
                input = (input + " " + results[0]).trim()
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("Скажите или введите команду", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Например: напомни завтра в 10 позвонить в МТПП") },
            minLines = 3,
        )
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(
                            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                        )
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().language)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Слушаю…")
                        // пауза перед автозавершением записи (3 сек)
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
                    }
                    speechLauncher.launch(intent)
                },
            ) {
                Text("🎤 Голос")
            }

            Button(
                onClick = {
                    busy = true
                    reply = ""
                    scope.launch {
                        try {
                            val resp = withContext(Dispatchers.IO) {
                                ApiClient.api.command(AgentCommandRequest(input.trim()))
                            }
                            reply = resp.reply ?: "(нет ответа)"
                            // Обновляем виджеты — команда могла создать событие/напоминание
                            withContext(Dispatchers.IO) {
                                CalendarWidget().updateAll(context)
                                ListWidget().updateAll(context)
                            }
                        } catch (e: Exception) {
                            reply = "Ошибка: ${e.message}"
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy && input.isNotBlank(),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text("Отправить")
            }
        }

        if (reply.isNotBlank()) {
            Spacer(Modifier.height(16.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(reply, modifier = Modifier.padding(16.dp))
            }
        }

        Spacer(Modifier.height(20.dp))
        Text("Создать вручную", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onManualCreate("news") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9E9E9E)),
        ) { Text("Новость") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onManualCreate("event") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9E9E9E)),
        ) { Text("Мероприятие") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onManualCreate("measure") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9E9E9E)),
        ) { Text("Мера поддержки") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onManualCreate("employee") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9E9E9E)),
        ) { Text("Сотрудник") }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { onManualCreate("partner") },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(6.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9E9E9E)),
        ) { Text("Ключевой партнёр") }
    }
}
