package ru.svoytil.agent.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Хранение токена устройства.
 *
 * TODO(безопасность): заменить на хранение в Android Keystore / EncryptedSharedPreferences,
 * чтобы токен не лежал в открытом виде.
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("agent_prefs", Context.MODE_PRIVATE)

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    val isRegistered: Boolean get() = !token.isNullOrBlank()

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val KEY_TOKEN = "device_token"
    }
}
