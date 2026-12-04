package ru.svoytil.agent.ui

import android.content.Intent
import android.net.Uri
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import ru.svoytil.agent.data.AgentCommandRequest
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.ContentDraftCreateRequest
import ru.svoytil.agent.data.NewsCreateRequest

private fun typeTitle(type: String): String = when (type) {
    "news" -> "Новость"
    "event" -> "Мероприятие"
    "measure" -> "Мера поддержки"
    "employee" -> "Сотрудник"
    "partner" -> "Ключевой партнёр"
    else -> "Создание"
}

/** Ручное создание контента (без ИИ). type: news | event | measure. */
@Composable
fun ManualCreateScreen(type: String, onBack: () -> Unit, onNewsCreated: () -> Unit = {}, onGenerated: () -> Unit = {}) {
    var title by remember { mutableStateOf("") }
    var shortText by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var link by remember { mutableStateOf("") }
    var videoUrl by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var shortDescription by remember { mutableStateOf("") }
    var startDate by remember { mutableStateOf("") }
    var endDate by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var position by remember { mutableStateOf("") }
    var website by remember { mutableStateOf("") }
    var order by remember { mutableStateOf("") }

    var toSite by remember { mutableStateOf(true) }
    var toVk by remember { mutableStateOf(false) }

    var photoUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    val context = LocalContext.current
    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetMultipleContents()
    ) { uris ->
        if (uris.isNotEmpty()) {
            photoUris = (photoUris + uris).take(5)
        }
    }

    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    var aiInput by remember { mutableStateOf("") }
    var aiBusy by remember { mutableStateOf(false) }

    val speechLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val results = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            if (!results.isNullOrEmpty()) {
                aiInput = (aiInput + " " + results[0]).trim()
            }
        }
    }

    fun generateWithAi() {
        val prompt = "Создай ${typeTitle(type)}: ${aiInput.trim()}"
        scope.launch {
            aiBusy = true
            message = null
            try {
                val resp = withContext(Dispatchers.IO) { ApiClient.api.command(AgentCommandRequest(prompt)) }
                if (resp.status == "failed") {
                    message = resp.reply ?: "Не удалось сгенерировать"
                } else {
                    onGenerated()
                }
            } catch (e: Exception) {
                message = "Ошибка: ${e.message}"
            } finally {
                aiBusy = false
            }
        }
    }

    fun submit() {
        scope.launch {
            busy = true
            message = null
            try {
                withContext(Dispatchers.IO) {
                    val id = when (type) {
                        "news" -> ApiClient.api.createNews(
                            NewsCreateRequest(
                                title = title.trim(),
                                shortText = shortText.trim().ifBlank { null },
                                body = body.trim(),
                                link = link.trim().ifBlank { null },
                                rutubeIframe = videoUrl.trim().ifBlank { null },
                                targets = buildList {
                                    if (toSite) add("site")
                                    if (toVk) add("vk")
                                },
                            )
                        ).id
                        "event" -> ApiClient.api.createContentDraft(
                            ContentDraftCreateRequest(
                                contentType = "event",
                                title = title.trim(),
                                payload = mapOf(
                                    "title" to title.trim(),
                                    "description" to description.trim(),
                                    "short_description" to shortDescription.trim(),
                                    "start_date" to startDate.trim(),
                                    "end_date" to endDate.trim(),
                                    "location" to location.trim(),
                                    "address" to address.trim(),
                                ),
                            )
                        ).id
                        "employee", "partner" -> ApiClient.api.createContentDraft(
                            ContentDraftCreateRequest(
                                contentType = "team",
                                title = title.trim(),
                                payload = mapOf(
                                    "member_type" to type,
                                    "full_name" to title.trim(),
                                    "position" to position.trim(),
                                    "description" to description.trim(),
                                    "website" to website.trim(),
                                    "order" to order.trim(),
                                ),
                            )
                        ).id
                        else -> ApiClient.api.createContentDraft(
                            ContentDraftCreateRequest(
                                contentType = "measure",
                                title = title.trim(),
                                payload = mapOf(
                                    "title" to title.trim(),
                                    "description" to description.trim(),
                                ),
                            )
                        ).id
                    }
                    for (uri in photoUris) {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        if (bytes != null) {
                            val part = MultipartBody.Part.createFormData(
                                "file", "photo.jpg",
                                bytes.toRequestBody("image/*".toMediaTypeOrNull()),
                            )
                            val isCover = "false".toRequestBody("text/plain".toMediaTypeOrNull())
                            if (type == "news") {
                                ApiClient.api.uploadNewsImage(id, part, isCover)
                            } else {
                                ApiClient.api.uploadContentImage(id, part, isCover)
                            }
                        }
                    }
                    // Ручной ввод → публикуем сразу (без согласования)
                    when (type) {
                        "news" -> ApiClient.api.approveNews(id)
                        "event", "measure", "employee", "partner" -> ApiClient.api.approveContentDraft(id)
                    }
                }
                message = "Опубликовано на сайт."
            } catch (e: Exception) {
                message = "Ошибка: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            TextButton(onClick = onBack) { Text("← Назад", color = Color.White) }
            Text(
                typeTitle(type),
                style = MaterialTheme.typography.titleLarge,
                color = Color.White,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            Spacer(Modifier.height(12.dp))

        // ИИ-помощник: опишите своими словами
        Text("ИИ-помощник", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(
            value = aiInput,
            onValueChange = { aiInput = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Опишите своими словами, что сделать") },
            minLines = 2,
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                        putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault().language)
                        putExtra(RecognizerIntent.EXTRA_PROMPT, "Слушаю…")
                        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
                    }
                    speechLauncher.launch(intent)
                },
                enabled = !aiBusy,
            ) { Text("🎤") }
            Button(
                onClick = { generateWithAi() },
                enabled = !aiBusy && aiInput.isNotBlank(),
            ) {
                if (aiBusy) CircularProgressIndicator(Modifier.height(18.dp)) else Text("Сгенерировать")
            }
        }
        Spacer(Modifier.height(16.dp))
        Text("Или заполните вручную:", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(8.dp))

        when (type) {
            "news" -> {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Заголовок") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(shortText, { shortText = it }, Modifier.fillMaxWidth(), label = { Text("Превью (для соцсетей)") }, minLines = 2)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(body, { body = it }, Modifier.fillMaxWidth(), label = { Text("Текст новости") }, minLines = 3)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), label = { Text("Ссылка (необязательно)") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(videoUrl, { videoUrl = it }, Modifier.fillMaxWidth(), label = { Text("Видео-ссылка (Rutube)") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                Text("Куда публиковать:", style = MaterialTheme.typography.labelMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = toSite, onCheckedChange = { toSite = it })
                    Text("Сайт")
                    Checkbox(checked = toVk, onCheckedChange = { toVk = it })
                    Text("ВКонтакте")
                }
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { photoPicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("📷 Фото (${photoUris.size}/5)") }
            }
            "event" -> {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Название") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(shortDescription, { shortDescription = it }, Modifier.fillMaxWidth(), label = { Text("Краткое описание") }, minLines = 2)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Полное описание") }, minLines = 3)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(startDate, { startDate = it }, Modifier.fillMaxWidth(), label = { Text("Начало: 2026-12-10T10:00") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(endDate, { endDate = it }, Modifier.fillMaxWidth(), label = { Text("Окончание: 2026-12-10T12:00") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(location, { location = it }, Modifier.fillMaxWidth(), label = { Text("Место") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Адрес (необязательно)") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { photoPicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("📷 Фото (${photoUris.size}/5)") }
            }
            "employee", "partner" -> {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("ФИО") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(position, { position = it }, Modifier.fillMaxWidth(), label = { Text("Должность") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Описание") }, minLines = 3)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(website, { website = it }, Modifier.fillMaxWidth(), label = { Text("Ссылка на сайт (необязательно)") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(order, { order = it }, Modifier.fillMaxWidth(), label = { Text("Порядок отображения (цифра)") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { photoPicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("📷 Фото (${photoUris.size}/5)") }
            }
            else -> {
                OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Название меры") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Описание") }, minLines = 4)
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = { photoPicker.launch("image/*") },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("📷 Фото (${photoUris.size}/5)") }
            }
        }
        }

        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp))
        }

        Box(Modifier.fillMaxWidth().padding(16.dp)) {
            Button(
                onClick = { submit() },
                enabled = !busy && title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (busy) CircularProgressIndicator(Modifier.height(20.dp)) else Text("Создать")
            }
        }
    }
}
