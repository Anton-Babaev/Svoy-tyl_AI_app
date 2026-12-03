package ru.svoytil.agent.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Хранение токена устройства в EncryptedSharedPreferences (Android Keystore).
 *
 * Токен шифруется (AES256-GCM для значений, AES256-SIV для ключей) и не лежит
 * в открытом виде в SharedPreferences.
 */
class TokenStore(context: Context) {

    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "agent_prefs_secure",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    init {
        // Одноразовая миграция токена из старого plaintext-хранилища (agent_prefs).
        if (!prefs.contains(KEY_TOKEN)) {
            val legacy = context.getSharedPreferences("agent_prefs", Context.MODE_PRIVATE)
            val oldToken = legacy.getString(KEY_TOKEN, null)
            if (oldToken != null) {
                prefs.edit().putString(KEY_TOKEN, oldToken).apply()
                legacy.edit().remove(KEY_TOKEN).apply()
            }
        }
    }

    var token: String?
        get() = prefs.getString(KEY_TOKEN, null)
        set(value) = prefs.edit().putString(KEY_TOKEN, value).apply()

    val isRegistered: Boolean get() = !token.isNullOrBlank()

    fun clear() = prefs.edit().clear().apply()

    private companion object {
        const val KEY_TOKEN = "device_token"
    }
}
