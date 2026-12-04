package ru.svoytil.agent.service

import android.content.Context

/** Флаг «помощник включён» — чтобы переживать перезагрузку/закрытие приложения. */
object WakeWordPrefs {
    private const val PREFS = "wake_word_prefs"
    private const val KEY_ENABLED = "enabled"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, false)

    fun setEnabled(context: Context, value: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_ENABLED, value)
            .apply()
    }
}
