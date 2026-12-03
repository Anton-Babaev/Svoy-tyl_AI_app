package ru.svoytil.agent.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.ContentDraftDto

private fun typeLabel(type: String?): String = when (type) {
    "event" -> "Мероприятие"
    "project" -> "Проект"
    "measure" -> "Мера поддержки"
    "team" -> "Человек"
    else -> "Контент"
}

private fun summary(payload: Map<String, Any?>?): String {
    if (payload == null) return ""
    val parts = mutableListOf<String>()
    (payload["description"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add(it.take(140)) }
    (payload["location"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add("Место: $it") }
    (payload["position"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add("Должность: $it") }
    (payload["start_date"] as? String)?.takeIf { it.isNotBlank() }?.let {
        parts.add("Начало: ${it.take(16).replace('T', ' ')}")
    }
    return parts.joinToString("\n")
}

/** Контент (мероприятия/меры/проекты/люди), ожидающий согласования перед публикацией на сайт. */
@Composable
fun ContentApprovalScreen() {
    var drafts by remember { mutableStateOf<List<ContentDraftDto>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun reload() {
        scope.launch {
            try {
                drafts = withContext(Dispatchers.IO) { ApiClient.api.pendingContentDrafts() }
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Контент на согласование", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(8.dp))
        when {
            error != null -> Text("Ошибка: $error", color = MaterialTheme.colorScheme.error)
            drafts == null -> CircularProgressIndicator()
            drafts!!.isEmpty() -> Text("Нет контента на согласовании")
            else -> LazyColumn {
                items(drafts!!, key = { it.id }) { draft ->
                    ContentDraftCard(draft, onChanged = { reload() }, onError = { error = it })
                }
            }
        }
    }
}

@Composable
private fun ContentDraftCard(
    draft: ContentDraftDto,
    onChanged: () -> Unit,
    onError: (String) -> Unit,
) {
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text(
                "${typeLabel(draft.contentType)}: ${draft.title}",
                style = MaterialTheme.typography.titleSmall,
            )
            val s = summary(draft.payload)
            if (s.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(s, style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !busy,
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                withContext(Dispatchers.IO) { ApiClient.api.approveContentDraft(draft.id) }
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
                                withContext(Dispatchers.IO) { ApiClient.api.rejectContentDraft(draft.id) }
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
