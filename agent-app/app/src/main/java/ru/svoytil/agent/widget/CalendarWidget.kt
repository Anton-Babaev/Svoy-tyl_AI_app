package ru.svoytil.agent.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import androidx.glance.background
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
import ru.svoytil.agent.data.TokenStore

private const val PREFS = "widget_month"
private const val OFFSET = "offset"

private val DeltaKey = ActionParameters.Key<Int>("delta")

private object EventCache {
    @Volatile var days: Set<String> = emptySet()
    @Volatile var timestamp: Long = 0L
}

// Тёмная тема (как в Google Календаре)
private val BG = Color(0xFF1C1B1F)
private val CELL = Color(0xFF36323F)
private val SURFACE = Color(0xFF3A3742)
private val TEXT = Color(0xFFE6E1E5)
private val MUTED = Color(0xFF938F99)
private val PRIMARY = Color(0xFF9A82DB)
private val DOT = Color(0xFF4CAF50)
private val ON_PRIMARY = Color(0xFF1C1B1F)

/** Кнопки ‹ ›: меняют отображаемый месяц и обновляют конкретный виджет. */
class NavCallback : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val delta = parameters[DeltaKey] ?: 0
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putInt(OFFSET, prefs.getInt(OFFSET, 0) + delta).commit()
        // Glance: обновление виджета должно выполняться на главном потоке,
        // а инстансы перебираем явно через GlanceAppWidgetManager.
        withContext(Dispatchers.Main) {
            val manager = GlanceAppWidgetManager(context)
            manager.getGlanceIds(CalendarWidget::class.java).forEach { id ->
                CalendarWidget().update(context, id)
            }
        }
    }
}

class CalendarWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val offset = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(OFFSET, 0)
        val eventDays = fetchEventDays(context)
        provideContent {
            GlanceTheme {
                MonthContent(offset, eventDays)
            }
        }
    }

    private suspend fun fetchEventDays(context: Context): Set<String> {
        // Кэшируем точки событий на 10 минут, чтобы переключение месяца
        // не блокировалось сетевым запросом (иначе стрелки «не срабатывают»).
        val now = System.currentTimeMillis()
        if (now - EventCache.timestamp < 10 * 60 * 1000L) {
            return EventCache.days
        }
        return try {
            ApiClient.init { TokenStore(context).token }
            val events = withContext(Dispatchers.IO) { ApiClient.api.upcoming("month") }
            val days = events.map { it.startAt.take(10) }.toSet()
            EventCache.days = days
            EventCache.timestamp = now
            days
        } catch (e: Exception) {
            emptySet()
        }
    }

    @Composable
    private fun MonthContent(offset: Int, eventDays: Set<String>) {
        val month = YearMonth.now().plusMonths(offset.toLong())
        val today = LocalDate.now()
        val title = month.month.getDisplayName(JavaTextStyle.FULL_STANDALONE, Locale("ru")) +
            " " + month.year

        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(ColorProvider(BG))
                .padding(6.dp)
        ) {
            // Шапка: ‹  Название месяца  ›  +
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "‹",
                    modifier = GlanceModifier
                        .background(ColorProvider(SURFACE))
                        .cornerRadius(10.dp)
                        .clickable(actionRunCallback<NavCallback>(actionParametersOf(DeltaKey to -1)))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    style = TextStyle(fontSize = 28.sp, color = ColorProvider(TEXT))
                )
                Text(
                    title,
                    modifier = GlanceModifier.defaultWeight().padding(horizontal = 4.dp),
                    style = TextStyle(fontSize = 22.sp, color = ColorProvider(TEXT), textAlign = TextAlign.Center)
                )
                Text(
                    "›",
                    modifier = GlanceModifier
                        .background(ColorProvider(SURFACE))
                        .cornerRadius(10.dp)
                        .clickable(actionRunCallback<NavCallback>(actionParametersOf(DeltaKey to 1)))
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    style = TextStyle(fontSize = 28.sp, color = ColorProvider(TEXT))
                )
                Text(
                    "+",
                    modifier = GlanceModifier
                        .background(ColorProvider(SURFACE))
                        .cornerRadius(10.dp)
                        .clickable(actionStartActivity<MainActivity>())
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    style = TextStyle(fontSize = 28.sp, color = ColorProvider(TEXT))
                )
            }

            Spacer(GlanceModifier.height(8.dp))

            // Дни недели
            Row(modifier = GlanceModifier.fillMaxWidth()) {
                for (d in listOf("П", "В", "С", "Ч", "П", "С", "В")) {
                    Text(
                        d,
                        modifier = GlanceModifier.defaultWeight(),
                        style = TextStyle(fontSize = 12.sp, color = ColorProvider(MUTED), textAlign = TextAlign.Center)
                    )
                }
            }

            Spacer(GlanceModifier.height(6.dp))

            // Сетка 6x7 (табличный вид: фон ячеек + зазоры), заполняет остаток
            val first = month.atDay(1)
            val startOffset = first.dayOfWeek.value - 1 // понедельник = 0
            val daysInMonth = month.lengthOfMonth()
            for (week in 0 until 6) {
                Row(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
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
                                .padding(1.dp)
                                .background(ColorProvider(CELL)),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            if (inMonth) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(
                                        dayNum.toString(),
                                        modifier = if (isToday) {
                                            GlanceModifier
                                                .background(ColorProvider(PRIMARY))
                                                .cornerRadius(16.dp)
                                                .padding(horizontal = 7.dp, vertical = 2.dp)
                                        } else {
                                            GlanceModifier.padding(top = 3.dp)
                                        },
                                        style = TextStyle(
                                            fontSize = 14.sp,
                                            color = ColorProvider(if (isToday) ON_PRIMARY else TEXT),
                                        )
                                    )
                                    if (key in eventDays) {
                                        Text("•", style = TextStyle(fontSize = 10.sp, color = ColorProvider(DOT)))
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
