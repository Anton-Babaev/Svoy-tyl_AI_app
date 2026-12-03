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
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.padding
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.svoytil.agent.MainActivity
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.CalendarEventDto
import ru.svoytil.agent.data.TokenStore
import ru.svoytil.agent.util.formatEventDateTime

private val EventIdKey = ActionParameters.Key<Long>("event_id")

/** Виджет-список ближайших задач/мероприятий/дней рождения. */
class ListWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val events = fetchEvents(context)
        provideContent {
            GlanceTheme {
                ListContent(context, events)
            }
        }
    }

    private suspend fun fetchEvents(context: Context): List<CalendarEventDto> {
        return try {
            ApiClient.init { TokenStore(context).token }
            withContext(Dispatchers.IO) { ApiClient.api.upcoming("week") }
        } catch (e: Exception) {
            emptyList()
        }
    }

    @Composable
    private fun ListContent(context: Context, events: List<CalendarEventDto>) {
        Column(
            modifier = GlanceModifier.fillMaxSize()
                .background(ColorProvider(Color(0xFF1C1B1F)))
                .padding(12.dp)
        ) {
            Text(
                "Ближайшие дела",
                style = TextStyle(fontSize = 16.sp, color = ColorProvider(Color(0xFF9A82DB)))
            )

            if (events.isEmpty()) {
                Text(
                    "Пока пусто",
                    modifier = GlanceModifier.padding(top = 8.dp),
                    style = TextStyle(fontSize = 14.sp, color = ColorProvider(Color(0xFF938F99)))
                )
            } else {
                for (event in events.take(6)) {
                    Column(
                        modifier = GlanceModifier.fillMaxWidth()
                            .clickable(actionStartActivity<MainActivity>(actionParametersOf(EventIdKey to event.id)))
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            event.title,
                            style = TextStyle(fontSize = 14.sp, color = ColorProvider(Color(0xFFE6E1E5)))
                        )
                        Text(
                            formatEventDateTime(event.startAt),
                            style = TextStyle(fontSize = 12.sp, color = ColorProvider(Color(0xFF938F99)))
                        )
                    }
                }
            }
        }
    }
}
