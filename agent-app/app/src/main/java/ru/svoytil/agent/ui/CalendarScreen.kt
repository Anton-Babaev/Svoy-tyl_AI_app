package ru.svoytil.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.CalendarEventDto
import ru.svoytil.agent.util.formatEventDateTime
import ru.svoytil.agent.widget.invalidateCalendarWidgetCache
import ru.svoytil.agent.widget.refreshCalendarWidgets
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle
import java.util.Locale

@Composable
fun CalendarScreen(openEventId: Long = -1L, openDay: String? = null, onBack: (() -> Unit)? = null) {
    var month by remember { mutableStateOf(YearMonth.now()) }
    var selectedDay by remember { mutableStateOf<LocalDate?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var events by remember { mutableStateOf<List<CalendarEventDto>>(emptyList()) }
    var upcoming by remember { mutableStateOf<List<CalendarEventDto>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableStateOf(0) }
    var formKind by remember { mutableStateOf<String?>(null) }
    var editingEvent by remember { mutableStateOf<CalendarEventDto?>(null) }
    var viewingEvent by remember { mutableStateOf<CalendarEventDto?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(openEventId, openDay) {
        if (openDay != null) {
            try {
                val d = LocalDate.parse(openDay)
                selectedDay = d
                month = YearMonth.from(d)
            } catch (e: Exception) {
                // невалидная дата — игнорируем
            }
        }
        if (openEventId > 0) {
            try {
                viewingEvent = withContext(Dispatchers.IO) { ApiClient.api.getEvent(openEventId) }
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    fun deleteEventNow(ev: CalendarEventDto) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val resp = ApiClient.api.deleteEvent(ev.id)
                    if (!resp.isSuccessful) throw RuntimeException("Ошибка удаления (${resp.code()})")
                }
                invalidateCalendarWidgetCache()
                withContext(Dispatchers.IO) { refreshCalendarWidgets(context) }
                viewingEvent = null
                showDeleteConfirm = false
                refreshKey++
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    LaunchedEffect(month, refreshKey) {
        loading = true
        try {
            val start = month.atDay(1).toString()
            val end = month.plusMonths(1).atDay(1).toString()
            events = withContext(Dispatchers.IO) { ApiClient.api.calendarRange(start, end) }
                .filter { it.kind == "task" || it.kind == "reminder" || it.kind == "event" || it.kind == "birthday" }
            upcoming = withContext(Dispatchers.IO) { ApiClient.api.upcoming("week") }
                .filter { it.kind == "task" || it.kind == "reminder" || it.kind == "event" || it.kind == "birthday" }
            error = null
        } catch (e: Exception) {
            error = e.message
        } finally {
            loading = false
        }
    }

    val selectedEvents = remember(events, selectedDay) {
        val d = selectedDay?.toString()
        events.filter { d != null && it.startAt.take(10) == d }
    }

    Column(Modifier.fillMaxWidth().statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            if (onBack != null) {
                Box(Modifier.fillMaxWidth()) {
                    TextButton(onClick = { onBack() }) { Text("← Назад") }
                    Text(
                        "Календарь",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.align(Alignment.Center),
                    )
                }
            }
            // Шапка: ‹ Месяц ›
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "‹",
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { month = month.minusMonths(1) }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                Text(
                    month.month.getDisplayName(TextStyle.FULL_STANDALONE, Locale("ru")) +
                        " " + month.year,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    textAlign = TextAlign.Center,
                )
                Text(
                    "›",
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { month = month.plusMonths(1) }
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                TextButton(onClick = { showCreateDialog = true }) {
                    Text("+", style = MaterialTheme.typography.titleLarge)
                }
            }

            Spacer(Modifier.height(12.dp))

            // Дни недели
            Row(Modifier.fillMaxWidth()) {
                for (d in listOf("П", "В", "С", "Ч", "П", "С", "В")) {
                    Text(
                        d,
                        modifier = Modifier.weight(1f),
                        textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }

            Spacer(Modifier.height(4.dp))

            // Сетка 6x7
            val first = month.atDay(1)
            val startOffset = first.dayOfWeek.value - 1 // понедельник = 0
            val daysInMonth = month.lengthOfMonth()
            val today = LocalDate.now()
            for (week in 0 until 6) {
                Row(Modifier.fillMaxWidth()) {
                    for (d in 0 until 7) {
                        val dayNum = week * 7 + d - startOffset + 1
                        val date = if (dayNum in 1..daysInMonth) month.atDay(dayNum) else null
                        val dayEvents = if (date != null) {
                            events.filter { it.startAt.take(10) == date.toString() }
                        } else emptyList()
                        DayCell(
                            dayNum = dayNum,
                            date = date,
                            isSelected = date == selectedDay,
                            isToday = date == today,
                            events = dayEvents,
                            onClick = { selectedDay = date },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // События выбранного дня (или ближайшие дела, если день не выбран)
            val dayTitle = selectedDay?.let {
                val weekday = it.dayOfWeek.getDisplayName(TextStyle.FULL, Locale("ru"))
                "$weekday, ${it.dayOfMonth} " +
                    it.month.getDisplayName(TextStyle.FULL, Locale("ru")) + " " + it.year
            } ?: "Ближайшие дела"
            val visibleEvents = if (selectedDay != null) selectedEvents else upcoming

            Text(dayTitle, style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))

            when {
                error != null -> Text("Ошибка: $error", color = MaterialTheme.colorScheme.error)
                loading -> CircularProgressIndicator()
                visibleEvents.isEmpty() -> Text(
                    "Нет событий",
                    color = MaterialTheme.colorScheme.outline
                )
                else -> Column {
                    visibleEvents.forEach { event ->
                        val color = if (event.kind == "birthday") {
                            Color(0xFFFDD835)
                        } else {
                            when (event.importance) {
                                "medium" -> Color(0xFF43A047)
                                "low" -> Color(0xFF1E88E5)
                                else -> Color(0xFFE53935)
                            }
                        }
                        Card(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable { viewingEvent = event }
                        ) {
                            Column(Modifier.padding(12.dp)) {
                                Text(event.title, style = MaterialTheme.typography.titleSmall, color = color)
                                Text(formatEventDateTime(event.startAt), style = MaterialTheme.typography.bodySmall)
                                event.location?.let { Text("📍 $it", style = MaterialTheme.typography.bodySmall) }
                            }
                        }
                    }
                }
            }
        }

    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Что создать?") },
            text = {
                Column {
                    TextButton(
                        onClick = { showCreateDialog = false; formKind = "task" },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Задача", modifier = Modifier.fillMaxWidth()) }
                    TextButton(
                        onClick = { showCreateDialog = false; formKind = "birthday" },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("День рождения", modifier = Modifier.fillMaxWidth()) }
                }
            },
            confirmButton = {},
        )
    }

    if (formKind != null) {
        CalendarEventForm(
            kind = formKind!!,
            event = editingEvent,
            initialDate = selectedDay?.toString(),
            onBack = { formKind = null; editingEvent = null },
            onSaved = {
                formKind = null
                editingEvent = null
                refreshKey++
            },
        )
    }

    if (viewingEvent != null) {
        val ev = viewingEvent!!
        val color = if (ev.kind == "birthday") {
            Color(0xFFFDD835)
        } else {
            when (ev.importance) {
                "medium" -> Color(0xFF43A047)
                "low" -> Color(0xFF1E88E5)
                else -> Color(0xFFE53935)
            }
        }
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(16.dp)
        ) {
            Box(Modifier.fillMaxWidth()) {
                TextButton(onClick = { viewingEvent = null }) { Text("← Назад") }
                Text(
                    if (ev.kind == "birthday") "День рождения" else "Задача",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(ev.title, style = MaterialTheme.typography.titleLarge, color = color)
            Spacer(Modifier.height(4.dp))
            Text(formatEventDateTime(ev.startAt), style = MaterialTheme.typography.bodyMedium)
            ev.location?.let { Text("📍 $it", style = MaterialTheme.typography.bodyMedium) }
            ev.description?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = { editingEvent = ev; formKind = ev.kind; viewingEvent = null },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Редактировать") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { showDeleteConfirm = true },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Удалить", color = MaterialTheme.colorScheme.error) }
        }
    }

    if (showDeleteConfirm && viewingEvent != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Удалить?") },
            text = { Text("Задача будет удалена без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = { deleteEventNow(viewingEvent!!) }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun DayCell(
    dayNum: Int,
    date: LocalDate?,
    isSelected: Boolean,
    isToday: Boolean,
    events: List<CalendarEventDto>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = Color(0xFFD8D5DE)
    if (date == null) {
        Box(modifier = modifier.aspectRatio(1f).border(0.5.dp, borderColor))
        return
    }
    val bg = when {
        isSelected -> MaterialTheme.colorScheme.primary
        isToday -> MaterialTheme.colorScheme.primaryContainer
        else -> Color.Transparent
    }
    val fg = if (isSelected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .border(0.5.dp, borderColor)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.TopCenter,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(2.dp),
        ) {
            Text(
                dayNum.toString(),
                color = fg,
                style = MaterialTheme.typography.bodyMedium,
            )
            events.take(2).forEach { ev ->
                val color = if (ev.kind == "birthday") {
                    Color(0xFFF9A825)
                } else {
                    when (ev.importance) {
                        "medium" -> Color(0xFF43A047)
                        "low" -> Color(0xFF1E88E5)
                        else -> Color(0xFFE53935)
                    }
                }
                Text(
                    if (ev.kind == "birthday") "🎂" else ev.title.take(8),
                    color = color,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
