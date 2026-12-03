package ru.svoytil.agent.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import ru.svoytil.agent.BuildConfig
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.NewsDto
import ru.svoytil.agent.data.NewsImageDto
import ru.svoytil.agent.data.NewsUpdateRequest

private fun imageUrl(filePath: String): String {
    val name = filePath.substringAfterLast('/')
    return BuildConfig.API_BASE_URL.trimEnd('/') + "/uploads/news/" + name
}

/** Новости на согласовании: редактирование + фото + утверждение. */
@Composable
fun NewsScreen() {
    var news by remember { mutableStateOf<List<NewsDto>?>(null) }
    var attention by remember { mutableStateOf<List<NewsDto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun reload() {
        scope.launch {
            try {
                news = withContext(Dispatchers.IO) { ApiClient.api.pendingNews() }
                attention = withContext(Dispatchers.IO) { ApiClient.api.attentionNews() }
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("На согласование", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        when {
            error != null -> Text("Ошибка: $error", color = MaterialTheme.colorScheme.error)
            news == null -> CircularProgressIndicator()
            news!!.isEmpty() -> Text("Нет новостей на согласовании. Создайте голосом: «опубликуй новость…»")
            else -> LazyColumn {
                items(news!!, key = { it.id }) { item ->
                    NewsCard(item, onChanged = { reload() }, onError = { error = it })
                }
            }
        }

        // Новости с частичной/неудавшейся публикацией — можно повторить
        if (!attention.isNullOrEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Требуют внимания", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(8.dp))
            attention!!.forEach { item ->
                AttentionCard(
                    item,
                    onRetried = { reload() },
                    onDeleted = { reload() },
                    onError = { error = it },
                )
            }
        }
    }
}

/** Карточка новости со статусом partial/failed: детали ошибки, повтор, удаление. */
@Composable
private fun AttentionCard(
    item: NewsDto,
    onRetried: () -> Unit,
    onDeleted: () -> Unit,
    onError: (String) -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val failedTargets = item.publishedTargets
        ?.filterValues { it is Map<*, *> && it["ok"] != true }
        ?: emptyMap()

    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall)
            Text(
                if (item.status == "partial") "Частично опубликовано" else "Публикация не удалась",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { showDetails = !showDetails }) {
                    Text(if (showDetails) "Скрыть" else "В чём проблема")
                }
                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                withContext(Dispatchers.IO) {
                                    val resp = ApiClient.api.deleteNews(item.id)
                                    if (!resp.isSuccessful) throw RuntimeException("Ошибка удаления (${resp.code()})")
                                }
                                onDeleted()
                            } catch (e: Exception) {
                                onError(e.message ?: "Ошибка удаления")
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Удалить") }
            }

            if (showDetails) {
                Spacer(Modifier.height(6.dp))
                if (failedTargets.isEmpty()) {
                    Text("Деталей об ошибке нет", style = MaterialTheme.typography.bodySmall)
                } else {
                    failedTargets.forEach { (target, info) ->
                        val err = (info as? Map<*, *>)?.get("error")?.toString() ?: "неизвестная ошибка"
                        Text(
                            "$target: $err",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Button(
                enabled = !busy,
                onClick = {
                    scope.launch {
                        busy = true
                        try {
                            withContext(Dispatchers.IO) { ApiClient.api.retryNews(item.id) }
                            onRetried()
                        } catch (e: Exception) {
                            onError(e.message ?: "Ошибка повторной публикации")
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text("Повторить публикацию") }
        }
    }
}

@Composable
private fun NewsCard(
    item: NewsDto,
    onChanged: () -> Unit,
    onError: (String) -> Unit,
) {
    var title by remember(item.id) { mutableStateOf(item.title) }
    var shortText by remember(item.id) { mutableStateOf(item.shortText ?: "") }
    var body by remember(item.id) { mutableStateOf(item.body) }
    var link by remember(item.id) { mutableStateOf(item.link ?: "") }
    var videoUrl by remember(item.id) { mutableStateOf(item.rutubeIframe ?: "") }
    var images by remember(item.id) { mutableStateOf<List<NewsImageDto>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    suspend fun reloadImages() {
        images = withContext(Dispatchers.IO) { ApiClient.api.newsImages(item.id) }
    }

    LaunchedEffect(item.id) {
        try { reloadImages() } catch (_: Exception) { }
    }

    val photoPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }
                    if (bytes != null) {
                        val part = MultipartBody.Part.createFormData(
                            "file", "photo.jpg",
                            bytes.toRequestBody("image/*".toMediaTypeOrNull()),
                        )
                        val isCover = "false".toRequestBody("text/plain".toMediaTypeOrNull())
                        withContext(Dispatchers.IO) { ApiClient.api.uploadNewsImage(item.id, part, isCover) }
                        reloadImages()
                    }
                } catch (e: Exception) {
                    onError(e.message ?: "Ошибка загрузки фото")
                } finally {
                    busy = false
                }
            }
        }
    }

    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Заголовок") },
                singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = shortText,
                onValueChange = { shortText = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Превью (для соцсетей)") },
                minLines = 2,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = body,
                onValueChange = { body = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Текст новости") },
                minLines = 3,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = link,
                onValueChange = { link = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Ссылка (необязательно)") },
                singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = videoUrl,
                onValueChange = { videoUrl = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Видео-ссылка (Rutube)") },
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))

            // Фото (до 5), тап по фото — сделать главным
            Text("Фото (${images.size}/5)", style = MaterialTheme.typography.labelMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (img in images) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(
                            model = imageUrl(img.filePath),
                            contentDescription = "фото",
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(
                                    width = if (img.isCover) 2.dp else 0.dp,
                                    color = MaterialTheme.colorScheme.primary,
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .clickable {
                                    scope.launch {
                                        try {
                                            withContext(Dispatchers.IO) {
                                                ApiClient.api.setCoverImage(item.id, img.id)
                                            }
                                            reloadImages()
                                        } catch (e: Exception) {
                                            onError(e.message ?: "Ошибка")
                                        }
                                    }
                                },
                            contentScale = ContentScale.Crop,
                        )
                        Text(
                            if (img.isCover) "главное" else "",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
                if (images.size < 5) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(enabled = !busy) { photoPicker.launch("image/*") },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text("+", style = MaterialTheme.typography.titleLarge)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !busy && title.isNotBlank() && body.isNotBlank(),
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                withContext(Dispatchers.IO) {
                                    ApiClient.api.updateNews(
                                        item.id,
                                        NewsUpdateRequest(
                                            title = title.trim(),
                                            shortText = shortText.trim().ifBlank { null },
                                            body = body.trim(),
                                            link = link.trim().ifBlank { null },
                                            rutubeIframe = videoUrl.trim().ifBlank { null },
                                        ),
                                    )
                                }
                                onChanged()
                            } catch (e: Exception) {
                                onError(e.message ?: "Ошибка сохранения")
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Сохранить") }

                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                withContext(Dispatchers.IO) { ApiClient.api.approveNews(item.id) }
                                onChanged()
                            } catch (e: Exception) {
                                onError(e.message ?: "Ошибка публикации")
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Опубликовать") }

                OutlinedButton(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                withContext(Dispatchers.IO) { ApiClient.api.rejectNews(item.id) }
                                onChanged()
                            } catch (e: Exception) {
                                onError(e.message ?: "Ошибка")
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Отклонить") }
            }
        }
    }
}
