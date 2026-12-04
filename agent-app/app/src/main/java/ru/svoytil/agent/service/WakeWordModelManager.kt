package ru.svoytil.agent.service

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * Загрузка и распаковка русской модели Vosk для офлайн wake-word.
 * Модель качается с нашего сервера (alphacephei.com из РФ недоступен).
 */
object WakeWordModelManager {
    const val MODEL_DIR_NAME = "vosk-model-small-ru-0.22"
    private const val MODEL_URL =
        "https://agent.svoy-til.ru/uploads/models/vosk-model-small-ru-0.22.zip"

    fun modelsRoot(context: Context): File = File(context.filesDir, "models")

    fun modelDir(context: Context): File = File(modelsRoot(context), MODEL_DIR_NAME)

    /** Готова ли модель (есть ключевой файл). */
    fun isReady(context: Context): Boolean = File(modelDir(context), "am/final.mdl").isFile

    /**
     * Скачивает ZIP и распаковывает в filesDir/models.
     * [onProgress] — 0..100.
     */
    suspend fun downloadAndExtract(context: Context, onProgress: (Int) -> Unit) =
        withContext(Dispatchers.IO) {
            val zipFile = File(context.cacheDir, "vosk-model-ru.zip")
            val conn = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 180_000
                connect()
            }
            val total = conn.contentLengthLong
            var downloaded = 0L
            conn.inputStream.use { input ->
                zipFile.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var n = input.read(buf)
                    while (n > 0) {
                        out.write(buf, 0, n)
                        downloaded += n
                        if (total > 0) onProgress(((downloaded * 100) / total).toInt().coerceIn(0, 99))
                        n = input.read(buf)
                    }
                }
            }
            val root = modelsRoot(context)
            root.mkdirs()
            ZipInputStream(zipFile.inputStream().buffered()).use { zin ->
                var entry = zin.nextEntry
                while (entry != null) {
                    val target = File(root, entry.name)
                    if (entry.isDirectory) {
                        target.mkdirs()
                    } else {
                        target.parentFile?.mkdirs()
                        target.outputStream().use { out -> zin.copyTo(out) }
                    }
                    zin.closeEntry()
                    entry = zin.nextEntry
                }
            }
            zipFile.delete()
            onProgress(100)
        }
}
