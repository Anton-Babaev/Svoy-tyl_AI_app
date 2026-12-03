package ru.svoytil.agent.worker

import android.Manifest
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ru.svoytil.agent.App
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.CalendarEventDto
import ru.svoytil.agent.data.DueAckRequest
import ru.svoytil.agent.util.formatEventDateTime

/** Опрашивает /calendar/due и показывает локальные уведомления о напоминаниях. */
class ReminderWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        return try {
            val due = ApiClient.api.dueReminders()
            for (event in due) {
                showNotification(event)
            }
            // Явно подтверждаем доставку, чтобы не дублировать уведомления
            // (GET /calendar/due теперь read-only).
            if (due.isNotEmpty()) {
                ApiClient.api.ackDueReminders(DueAckRequest(due.map { it.id }))
            }
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    private fun showNotification(event: CalendarEventDto) {
        if (!canNotify()) return
        val manager = applicationContext.getSystemService(NotificationManager::class.java)
        val notification = NotificationCompat.Builder(applicationContext, App.CHANNEL_REMINDERS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(event.title)
            .setContentText(event.description ?: formatEventDateTime(event.startAt))
            .setAutoCancel(true)
            .build()
        manager.notify(event.id.toInt(), notification)
    }

    private fun canNotify(): Boolean =
        ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
}
