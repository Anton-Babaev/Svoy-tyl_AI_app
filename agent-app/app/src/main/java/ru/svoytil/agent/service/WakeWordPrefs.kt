package ru.svoytil.agent.service

import android.content.Context

/** Настройки и флаг голосового помощника (переживают перезапуск). */
object WakeWordPrefs {
    private const val PREFS = "wake_word_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PAUSE_MS = "pause_ms"
    private const val KEY_JOKES = "jokes"
    private const val KEY_VOICE = "voice"
    private const val KEY_NOTIFICATIONS = "notifications"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_ENABLED, value).apply()
    }

    /** Пауза тишины до окончания фразы (мс). По умолчанию 1200. */
    fun pauseMs(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_PAUSE_MS, 1200).coerceIn(800, 3000)

    fun setPauseMs(context: Context, value: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putInt(KEY_PAUSE_MS, value.coerceIn(800, 3000)).apply()
    }

    fun jokes(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_JOKES, true)

    fun setJokes(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_JOKES, value).apply()
    }

    fun voice(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_VOICE, "zahar") ?: "zahar"

    fun setVoice(context: Context, value: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY_VOICE, value).apply()
    }

    /** Показывать ли уведомления помощника («Слушаю…»). По умолчанию true. */
    fun notifications(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_NOTIFICATIONS, true)

    fun setNotifications(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putBoolean(KEY_NOTIFICATIONS, value).apply()
    }
}
