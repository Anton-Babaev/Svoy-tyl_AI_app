package ru.svoytil.agent.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.svoytil.agent.MainActivity
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.CalendarEventDto
import ru.svoytil.agent.data.TokenStore

private val DeltaKey = ActionParameters.Key<Int>("delta")
private val DayKey = ActionParameters.Key<String>("open_day")
private val OffsetKey = intPreferencesKey("offset")

private object EventCache {
    @Volatile var events: List<CalendarEventDto> = emptyList()
    @Volatile var timestamp: Long = 0L
}

// Тёмная тема
private val BG = Color(0xFF1C1B1F)        // фон виджета
private val LINE = Color(0xFF4A4753)      // линии сетки (границы ячеек)
private val CELL = Color(0xFF2A2733)      // ячейка
private val SURFACE = Color(0xFF3A3742)   // кнопки шапки
private val TEXT = Color(0xFFE6E1E5)
private val MUTED = Color(0xFF938F99)
private val PRIMARY = Color(0xFF9A82DB)
private val ON_PRIMARY = Color(0xFF1C1B1F)
private val WHITE = Color(0xFFFFFFFF)

// Цвета важности задач + дней рождения (фон выделения)
private val RED = Color(0xFFE53935)      // очень важно
private val GREEN = Color(0xFF43A047)    // важно
private val BLUE = Color(0xFF1E88E5)     // прочее
private val YELLOW = Color(0xFFFDD835)   // день рождения

/** Кнопки ‹ ›: меняют отображаемый месяц через state-API Glance. */
class NavCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val delta = parameters[DeltaKey] ?: 0
        updateAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId) { prefs ->
            prefs.toMutablePreferences().apply {
                this[OffsetKey] = (prefs[OffsetKey] ?: 0) + delta
            }
        }
        CalendarWidget().update(context, glanceId)
    }
}

/** Сбрасывает кэш событий — вызывать после изменения задач/дней рождения в приложении. */
fun invalidateCalendarWidgetCache() {
    EventCache.timestamp = 0L
}

/** Принудительно перерисовывает все экземпляры виджета (подтянет свежие события). */
suspend fun refreshCalendarWidgets(context: Context) {
    val manager = GlanceAppWidgetManager(context)
    val ids = manager.getGlanceIds(CalendarWidget::class.java)
    for (id in ids) {
        CalendarWidget().update(context, id)
    }
}

class CalendarWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val events = fetchEvents(context)
        provideContent {
            val offset = currentState<Preferences>()[OffsetKey] ?: 0
            GlanceTheme {
                MonthContent(offset, events)
            }
        }
    }

    private suspend fun fetchEvents(context: Context): List<CalendarEventDto> {
        val now = System.currentTimeMillis()
        if (now - EventCache.timestamp < 10 * 60 * 1000L) {
            return EventCache.events
        }
        return try {
            ApiClient.init { TokenStore(context).token }
            val all = withContext(Dispatchers.IO) { ApiClient.api.upcoming("month") }
            val filtered = all.filter { it.kind == "task" || it.kind == "reminder" || it.kind == "event" || it.kind == "birthday" }
            EventCache.events = filtered
            EventCache.timestamp = now
            filtered
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Composable
    private fun MonthContent(offset: Int, events: List<CalendarEventDto>) {
        val month = YearMonth.now().plusMonths(offset.toLong())
        val today = LocalDate.now()
        val title = month.month.getDisplayName(JavaTextStyle.FULL_STANDALONE, Locale("ru")) +
            " " + month.year
        val eventsByDay = events.groupBy { it.startAt.take(10) }

        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(ColorProvider(BG))
        ) {
            // Шапка
            Row(
                modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "‹",
                    modifier = GlanceModifier
                        .background(ColorProvider(SURFACE))
                        .cornerRadius(10.dp)
                        .clickable(actionRunCallback<NavCallback>(actionParametersOf(DeltaKey to -1)))
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    style = TextStyle(fontSize = 24.sp, color = ColorProvider(TEXT))
                )
                Text(
                    title,
                    modifier = GlanceModifier.defaultWeight().padding(horizontal = 4.dp),
                    style = TextStyle(fontSize = 18.sp, color = ColorProvider(TEXT), textAlign = TextAlign.Center)
                )
                Text(
                    "›",
                    modifier = GlanceModifier
                        .background(ColorProvider(SURFACE))
                        .cornerRadius(10.dp)
                        .clickable(actionRunCallback<NavCallback>(actionParametersOf(DeltaKey to 1)))
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    style = TextStyle(fontSize = 24.sp, color = ColorProvider(TEXT))
                )
                Text(
                    "+",
                    modifier = GlanceModifier
                        .background(ColorProvider(SURFACE))
                        .cornerRadius(10.dp)
                        .clickable(actionStartActivity<MainActivity>())
                        .padding(horizontal = 10.dp, vertical = 2.dp),
                    style = TextStyle(fontSize = 24.sp, color = ColorProvider(TEXT))
                )
            }

            Spacer(GlanceModifier.height(6.dp))

            // Дни недели
            Row(modifier = GlanceModifier.fillMaxWidth().padding(horizontal = 6.dp)) {
                for (d in listOf("П", "В", "С", "Ч", "П", "С", "В")) {
                    Text(
                        d,
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(fontSize = 12.sp, color = ColorProvider(MUTED), textAlign = TextAlign.Center)
                    )
                }
            }

            Spacer(GlanceModifier.height(4.dp))

            // Сетка — заполняет всю оставшуюся высоту виджета
            val first = month.atDay(1)
            val startOffset = first.dayOfWeek.value - 1
            val daysInMonth = month.lengthOfMonth()
            val weeks = (startOffset + daysInMonth + 6) / 7

            for (week in 0 until weeks) {
                Row(
                    modifier = GlanceModifier
                        .fillMaxWidth()
                        .defaultWeight()
                        .background(ColorProvider(LINE))
                ) {
                    for (d in 0 until 7) {
                            val dayNum = week * 7 + d - startOffset + 1
                            val inMonth = dayNum in 1..daysInMonth
                            val key = if (inMonth) {
                                String.format("%04d-%02d-%02d", month.year, month.monthValue, dayNum)
                            } else {
                                ""
                            }
                            val isToday = inMonth && month.year == today.year &&
                                month.monthValue == today.monthValue && dayNum == today.dayOfMonth

                            Box(
                                modifier = GlanceModifier.defaultWeight().fillMaxHeight()
                                    .background(ColorProvider(LINE))
                                    .padding(1.dp)
                            ) {
                                Box(
                                    modifier = GlanceModifier.fillMaxSize().background(ColorProvider(CELL)),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    if (inMonth) {
                                        Column(
                                            GlanceModifier
                                                .fillMaxSize()
                                                .clickable(
                                                    actionStartActivity<MainActivity>(
                                                        actionParametersOf(DayKey to key)
                                                    )
                                                )
                                        ) {
                                        Text(
                                            dayNum.toString(),
                                            modifier = GlanceModifier.fillMaxWidth().padding(top = 2.dp),
                                            style = TextStyle(
                                                fontSize = 13.sp,
                                                color = ColorProvider(if (isToday) PRIMARY else TEXT),
                                                textAlign = TextAlign.Center,
                                            ),
                                        )
                                        val dayEvents = eventsByDay[key] ?: emptyList()
                                        dayEvents.take(3).forEach { ev ->
                                            if (ev.kind == "birthday") {
                                                Text(
                                                    "🎂 " + ev.title.take(8),
                                                    modifier = GlanceModifier
                                                        .fillMaxWidth()
                                                        .background(ColorProvider(YELLOW))
                                                        .padding(horizontal = 2.dp, vertical = 1.dp),
                                                    style = TextStyle(fontSize = 11.sp, color = ColorProvider(ON_PRIMARY), textAlign = TextAlign.Start),
                                                    maxLines = 1,
                                                )
                                            } else {
                                                val color = when (ev.importance) {
                                                    "medium" -> GREEN
                                                    "low" -> BLUE
                                                    else -> RED
                                                }
                                                Text(
                                                    ev.title.take(10),
                                                    modifier = GlanceModifier
                                                        .fillMaxWidth()
                                                        .background(ColorProvider(color))
                                                        .padding(horizontal = 2.dp, vertical = 1.dp),
                                                    style = TextStyle(fontSize = 11.sp, color = ColorProvider(WHITE), textAlign = TextAlign.Start),
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                }
                                }
                            }
                        }
                    }
                }
        }
    }
}
