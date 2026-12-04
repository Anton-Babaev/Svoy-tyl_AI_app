package ru.svoytil.agent.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/** Одна запись в хранилище секретов. */
data class SecretItem(
    val id: String = "",
    val title: String = "",
    val value: String = "",
    val note: String = "",
    val createdAt: Long = 0L,
)

/**
 * Локальное шифрованное хранилище паролей и секретов.
 * Использует EncryptedSharedPreferences (AES-256-GCM, ключ в Android Keystore).
 * На сервер ничего не отправляется.
 */
class SecretsStore(context: Context) {
    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }
    private val gson = Gson()

    fun load(): List<SecretItem> {
        val json = prefs.getString(KEY_ITEMS, null) ?: return emptyList()
        return try {
            val type = object : TypeToken<List<SecretItem>>() {}.type
            gson.fromJson<List<SecretItem>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun save(items: List<SecretItem>) {
        prefs.edit().putString(KEY_ITEMS, gson.toJson(items)).apply()
    }

    fun add(title: String, value: String, note: String): List<SecretItem> {
        val items = load().toMutableList()
        items.add(
            0,
            SecretItem(
                id = UUID.randomUUID().toString(),
                title = title,
                value = value,
                note = note,
                createdAt = System.currentTimeMillis(),
            ),
        )
        save(items)
        return items
    }

    fun update(item: SecretItem): List<SecretItem> {
        val items = load().map { if (it.id == item.id) item else it }
        save(items)
        return items
    }

    fun delete(id: String): List<SecretItem> {
        val items = load().filter { it.id != id }
        save(items)
        return items
    }

    companion object {
        private const val FILE_NAME = "svoy_tyl_secrets"
        private const val KEY_ITEMS = "items_json"
    }
}
