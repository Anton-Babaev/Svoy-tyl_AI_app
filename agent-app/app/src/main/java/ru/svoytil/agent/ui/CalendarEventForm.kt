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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.CalendarEventCreateRequest
import ru.svoytil.agent.data.CalendarEventDto
import ru.svoytil.agent.data.CalendarEventUpdateRequest
import ru.svoytil.agent.widget.invalidateCalendarWidgetCache
import ru.svoytil.agent.widget.refreshCalendarWidgets

private fun parseMillis(s: String): Long? {
    return try {
        LocalDate.parse(s).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    } catch (e: Exception) {
        null
    }
}

private fun millisToDate(millis: Long): String {
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toString()
}

private fun formatDateShort(s: String): String {
    return try {
        val d = LocalDate.parse(s)
        "%02d.%02d.%d".format(d.dayOfMonth, d.monthValue, d.year)
    } catch (e: Exception) {
        s
    }
}

/**
 * Форма создания/редактирования задачи или дня рождения (отдельная от формы новостей).
 * kind: "task" | "birthday"; event != null — режим редактирования.
 */
@OptIn(ExperimentalMaterial3Api::class)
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

    val initialIso = event?.startAt ?: (initialDate ?: "")
    var title by remember { mutableStateOf(event?.title ?: "") }
    var importance by remember { mutableStateOf(event?.importance ?: "high") }
    var date by remember { mutableStateOf(initialIso.take(10)) }
    var time by remember {
        mutableStateOf(if (initialIso.length >= 16) initialIso.substring(11, 16) else "12:00")
    }
    var location by remember { mutableStateOf(event?.location ?: "") }
    var description by remember { mutableStateOf(event?.description ?: "") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    fun submit() {
        val ctx = context
        val startAt = if (date.isNotBlank()) "${date}T$time" else ""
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
                                startAt = startAt,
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
                                startAt = startAt,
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

    fun delete() {
        val ev = event ?: return
        val ctx = context
        scope.launch {
            busy = true
            message = null
            try {
                withContext(Dispatchers.IO) {
                    val resp = ApiClient.api.deleteEvent(ev.id)
                    if (!resp.isSuccessful) throw RuntimeException("Ошибка удаления (${resp.code()})")
                }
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
            .statusBarsPadding()
            .navigationBarsPadding()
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

        // Дата (и время для задач) — через календарь и прокрутку
        OutlinedButton(
            onClick = { showDatePicker = true },
            modifier = Modifier.fillMaxWidth(),
        ) {
            val label = if (date.isBlank()) {
                "📅 Выбрать дату"
            } else if (isTask) {
                "📅 ${formatDateShort(date)}   ⏰ $time"
            } else {
                "📅 ${formatDateShort(date)}"
            }
            Text(label)
        }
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
            enabled = !busy && title.isNotBlank() && date.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.height(20.dp)) else Text(if (event != null) "Сохранить" else "Создать")
        }

        if (event != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showDeleteConfirm = true },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text("Удалить", color = MaterialTheme.colorScheme.error)
            }
        }

        message?.let {
            Spacer(Modifier.height(12.dp))
            Text(it, color = MaterialTheme.colorScheme.primary)
        }
    }

    if (showDatePicker) {
        val datePickerState = rememberDatePickerState(
            initialSelectedDateMillis = parseMillis(date) ?: System.currentTimeMillis()
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { date = millisToDate(it) }
                    showDatePicker = false
                    if (isTask) showTimePicker = true
                }) { Text("Далее") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Отмена") }
            },
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showTimePicker) {
        val timePickerState = rememberTimePickerState(
            initialHour = time.substringBefore(":").toIntOrNull() ?: 12,
            initialMinute = time.substringAfter(":").toIntOrNull() ?: 0,
        )
        AlertDialog(
            onDismissRequest = { showTimePicker = false },
            title = { Text("Время") },
            text = { TimePicker(state = timePickerState) },
            confirmButton = {
                TextButton(onClick = {
                    time = "%02d:%02d".format(timePickerState.hour, timePickerState.minute)
                    showTimePicker = false
                }) { Text("Готово") }
            },
            dismissButton = {
                TextButton(onClick = { showTimePicker = false }) { Text("Отмена") }
            },
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Удалить?") },
            text = { Text("Задача будет удалена без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    delete()
                }) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Отмена") }
            },
        )
    }
}
