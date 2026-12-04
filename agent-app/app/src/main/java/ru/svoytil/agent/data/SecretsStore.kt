package ru.svoytil.agent.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.util.UUID

/** Поле секрета: название (например, «Сервисный аккаунт») и значение. */
data class SecretField(
    val label: String = "",
    val value: String = "",
)

/** Одна запись в хранилище секретов (может содержать несколько полей). */
data class SecretItem(
    val id: String = "",
    val title: String = "",
    /** Устаревшее одиночное поле — оставлено для миграции старого формата. */
    val value: String = "",
    val fields: List<SecretField> = emptyList(),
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
        val raw = try {
            val type = object : TypeToken<List<SecretItem>>() {}.type
            gson.fromJson<List<SecretItem>>(json, type) ?: emptyList()
        } catch (_: Exception) {
            return emptyList()
        }
        // Миграция старого формата (одно поле value → поле «Пароль»).
        return raw.map { item ->
            if (item.fields.isEmpty() && item.value.isNotBlank()) {
                item.copy(fields = listOf(SecretField("Пароль", item.value)), value = "")
            } else {
                item
            }
        }
    }

    fun save(items: List<SecretItem>) {
        prefs.edit().putString(KEY_ITEMS, gson.toJson(items)).apply()
    }

    fun add(title: String, fields: List<SecretField>, note: String): List<SecretItem> {
        val items = load().toMutableList()
        items.add(
            0,
            SecretItem(
                id = UUID.randomUUID().toString(),
                title = title,
                fields = fields,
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
