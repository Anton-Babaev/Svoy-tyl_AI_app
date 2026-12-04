package ru.svoytil.agent

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import ru.svoytil.agent.data.ApiClient
import java.io.File
import java.security.MessageDigest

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

    /** Скачивает APK с сервера, проверяет целостность (SHA-256) и запускает установку. */
    suspend fun downloadAndInstall(context: Context, onProgress: ((Int) -> Unit)? = null) {
        val latest = withContext(Dispatchers.IO) { ApiClient.api.latestVersion() }
        val url = latest.apkUrl ?: return

        val file = File(context.cacheDir, "update.apk")
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).build()
            ApiClient.okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) throw RuntimeException("Не удалось скачать APK (${resp.code})")
                val total = resp.body?.contentLength() ?: -1L
                resp.body?.byteStream()?.use { input ->
                    file.outputStream().use { output ->
                        val buffer = ByteArray(8192)
                        var downloaded = 0L
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            downloaded += n
                            if (total > 0) {
                                onProgress?.invoke(((downloaded * 100) / total).toInt().coerceIn(0, 99))
                            }
                        }
                    }
                }
            }

            // Проверка целостности: SHA-256 скачанного файла должен совпасть
            // с контрольной суммой, отданной сервером (защита от подмены/порчи).
            val expected = latest.apkSha256
            if (!expected.isNullOrBlank()) {
                val actual = sha256(file)
                if (!actual.equals(expected, ignoreCase = true)) {
                    file.delete()
                    throw RuntimeException("APK не прошёл проверку целостности (SHA-256)")
                }
            }
        }
        onProgress?.invoke(100)
        installApk(context, file)
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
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
