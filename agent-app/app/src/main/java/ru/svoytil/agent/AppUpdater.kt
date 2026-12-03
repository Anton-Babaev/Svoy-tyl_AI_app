package ru.svoytil.agent

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import ru.svoytil.agent.data.ApiClient
import java.io.File

/** Проверка и установка обновлений APK с сервера. */
object AppUpdater {

    /** Есть ли более новая версия на сервере. */
    suspend fun isUpdateAvailable(): Boolean {
        return try {
            val latest = withContext(Dispatchers.IO) { ApiClient.api.latestVersion() }
            latest.versionCode > BuildConfig.VERSION_CODE
        } catch (e: Exception) {
            false
        }
    }

    /** Скачивает APK с сервера и запускает установку. */
    suspend fun downloadAndInstall(context: Context) {
        val latest = withContext(Dispatchers.IO) { ApiClient.api.latestVersion() }
        val url = latest.apkUrl ?: return

        val file = File(context.cacheDir, "update.apk")
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).build()
            ApiClient.okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw RuntimeException("Не удалось скачать APK (${resp.code})")
                resp.body?.byteStream()?.use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        installApk(context, file)
    }

    private fun installApk(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
