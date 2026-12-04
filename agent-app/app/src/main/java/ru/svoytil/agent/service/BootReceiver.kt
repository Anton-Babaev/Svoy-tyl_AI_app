package ru.svoytil.agent.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** Автозапуск помощника после загрузки телефона / обновления приложения. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!WakeWordPrefs.isEnabled(context)) return
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, WakeWordService::class.java),
                )
            } catch (_: Exception) {
                // на новых Android фоновый запуск microphone-сервиса может быть заблокирован
            }
        }
    }
}
