package ru.svoytil.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.CalendarEventCreateRequest
import ru.svoytil.agent.data.CalendarEventDto
import ru.svoytil.agent.data.CalendarEventUpdateRequest
import ru.svoytil.agent.widget.invalidateCalendarWidgetCache
import ru.svoytil.agent.widget.refreshCalendarWidgets

/**
 * Форма создания/редактирования задачи или дня рождения (отдельная от формы новостей).
 * kind: "task" | "birthday"; event != null — режим редактирования.
 */
@Composable
fun CalendarEventForm(
    kind: String,
    event: CalendarEventDto? = null,
    initialDate: String? = null,
    onBack: () -> Unit,
    onSaved: () -> Unit = {},
) {
    val effectiveKind = event?.kind ?: kind
    val isTask = effectiveKind == "task"

    var title by remember { mutableStateOf(event?.title ?: "") }
    var importance by remember { mutableStateOf(event?.importance ?: "high") }
    var startDate by remember { mutableStateOf(event?.startAt?.take(16) ?: initialDate ?: "") }
    var location by remember { mutableStateOf(event?.location ?: "") }
    var description by remember { mutableStateOf(event?.description ?: "") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun submit() {
        val ctx = context
        scope.launch {
            busy = true
            message = null
            try {
                withContext(Dispatchers.IO) {
                    if (event == null) {
                        ApiClient.api.createEvent(
                            CalendarEventCreateRequest(
                                kind = effectiveKind,
                                title = title.trim(),
                                startAt = startDate.trim(),
                                description = description.trim().ifBlank { null },
                                location = location.trim().ifBlank { null },
                                importance = importance,
                                recurring = if (effectiveKind == "birthday") "yearly" else "none",
                            )
                        )
                    } else {
                        ApiClient.api.updateEvent(
                            event.id,
                            CalendarEventUpdateRequest(
                                title = title.trim(),
                                startAt = startDate.trim(),
                                description = description.trim().ifBlank { null },
                                location = location.trim().ifBlank { null },
                                importance = importance,
                            ),
                        )
                    }
                }
                // Обновить виджет с новыми задачами/днями рождения
                invalidateCalendarWidgetCache()
                refreshCalendarWidgets(ctx)
                onSaved()
            } catch (e: Exception) {
                message = "Ошибка: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Назад") }
            Text(
                when {
                    event != null -> "Редактирование"
                    effectiveKind == "birthday" -> "День рождения"
                    else -> "Задача"
                },
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            title,
            { title = it },
            Modifier.fillMaxWidth(),
            label = { Text(if (isTask) "Текст задачи" else "Имя") },
            singleLine = true,
        )
        Spacer(Modifier.height(6.dp))

        if (isTask) {
            Text("Важность:", style = MaterialTheme.typography.labelMedium)
            Row {
                TextButton(onClick = { importance = "high" }) { Text(if (importance == "high") "● Очень важно" else "Очень важно") }
                TextButton(onClick = { importance = "medium" }) { Text(if (importance == "medium") "● Важно" else "Важно") }
                TextButton(onClick = { importance = "low" }) { Text(if (importance == "low") "● Прочее" else "Прочее") }
            }
            Spacer(Modifier.height(6.dp))
        }

        OutlinedTextField(
            startDate,
            { startDate = it },
            Modifier.fillMaxWidth(),
            label = { Text(if (isTask) "Время: 2026-12-10T10:00" else "Дата рождения: 1990-05-15") },
            singleLine = true,
        )
        Spacer(Modifier.height(6.dp))

        if (isTask) {
            OutlinedTextField(
                location,
                { location = it },
                Modifier.fillMaxWidth(),
                label = { Text("Адрес (необязательно)") },
                singleLine = true,
            )
            Spacer(Modifier.height(6.dp))
        }

        OutlinedTextField(
            description,
            { description = it },
            Modifier.fillMaxWidth(),
            label = { Text("Заметка (необязательно)") },
            minLines = 2,
        )

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { submit() },
            enabled = !busy && title.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.height(20.dp)) else Text(if (event != null) "Сохранить" else "Создать")
        }

        message?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.primary)
        }
    }
}
