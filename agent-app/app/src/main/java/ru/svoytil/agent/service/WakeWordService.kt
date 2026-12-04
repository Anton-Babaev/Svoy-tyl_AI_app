package ru.svoytil.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import org.vosk.Model
import org.vosk.Recognizer
import ru.svoytil.agent.MainActivity
import ru.svoytil.agent.R

/**
 * Постоянное офлайн-прослушивание микрофона и детекция кодового слова «Джони».
 * Работает в foreground-сервисе (тип microphone). При детекции — показывает приложение
 * и обновляет уведомление. На время записи PTT прослушивание ставится на паузу
 * (микрофон эксклюзивен).
 */
class WakeWordService : Service() {

    companion object {
        const val WAKE_WORD = "джони"
        private const val GRAMMAR = """["джони", "джонни", "[unk]"]"""
        private const val CHANNEL_ID = "wake_word"
        private const val NOTIF_ID = 4242

        @Volatile
        private var instance: WakeWordService? = null

        /** Последний распознанный фрагмент (для диагностики в UI). */
        @Volatile
        var lastHeard: String = ""
            private set

        /** Последняя ошибка сервиса (для диагностики в UI). */
        @Volatile
        var lastError: String? = null
            private set

        fun isRunning(): Boolean = instance != null

        /** Временно отпустить микрофон (например, на время записи PTT). */
        fun pauseListening() {
            instance?.pauseInternal()
        }

        fun resumeListening() {
            instance?.resumeInternal()
        }
    }

    private var thread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var paused = false

    private var audioRecord: AudioRecord? = null
    private var model: Model? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startForegroundCompat(buildNotification("Слушаю «Джони»…"))
        if (thread == null) startListening()
        return START_STICKY
    }

    private fun startForegroundCompat(notif: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun startListening() {
        running = true
        lastHeard = ""
        lastError = null
        thread = Thread {
            var recognizer: Recognizer? = null
            try {
                val m = Model(WakeWordModelManager.modelDir(this).absolutePath)
                model = m
                recognizer = Recognizer(m, 16000.0f, GRAMMAR)
                val minBuf = AudioRecord.getMinBufferSize(
                    16000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                val bufSize = maxOf(minBuf, 8192)
                val readBuf = ByteArray(bufSize)
                while (running) {
                    if (paused) {
                        releaseRecord()
                        Thread.sleep(80)
                        continue
                    }
                    if (audioRecord == null) {
                        val rec = AudioRecord(
                            MediaRecorder.AudioSource.MIC,
                            16000,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            bufSize * 2,
                        )
                        if (rec.state != AudioRecord.STATE_INITIALIZED) {
                            rec.release()
                            lastError = "Микрофон недоступен (AudioRecord не инициализирован)"
                            Thread.sleep(500)
                            continue
                        }
                        rec.startRecording()
                        audioRecord = rec
                        lastError = null
                    }
                    val n = try {
                        audioRecord?.read(readBuf, 0, readBuf.size) ?: -1
                    } catch (_: Exception) {
                        -1
                    }
                    if (n > 0) {
                        val accepted = try {
                            recognizer.acceptWaveForm(readBuf, n)
                        } catch (_: Exception) {
                            false
                        }
                        val text = try {
                            val raw = if (accepted) recognizer.result else recognizer.partialResult
                            org.json.JSONObject(raw).optString(if (accepted) "text" else "partial", "")
                        } catch (_: Exception) {
                            ""
                        }
                        if (text.isNotBlank()) lastHeard = text
                        if (accepted && text.contains(WAKE_WORD, ignoreCase = true)) {
                            onWakeWordDetected()
                            Thread.sleep(1500)
                        }
                    }
                }
            } catch (e: Exception) {
                lastError = "Ошибка сервиса: ${e.message}"
            } finally {
                releaseRecord()
                try {
                    recognizer?.close()
                } catch (_: Exception) {
                }
                try {
                    model?.close()
                } catch (_: Exception) {
                }
                model = null
            }
        }.also { it.start() }
    }

    private fun releaseRecord() {
        try {
            audioRecord?.stop()
        } catch (_: Exception) {
        }
        try {
            audioRecord?.release()
        } catch (_: Exception) {
        }
        audioRecord = null
    }

    private fun onWakeWordDetected() {
        // Best-effort: показать приложение. На Android 10+ фоновый запуск activity
        // может быть заблокирован — тогда пользователь откроет приложение из уведомления.
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT,
                )
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildNotification("Услышал «Джони» — откройте приложение"))
        } catch (_: Exception) {
        }
    }

    private fun pauseInternal() {
        paused = true
    }

    private fun resumeInternal() {
        paused = false
    }

    override fun onDestroy() {
        running = false
        try {
            thread?.join(1200)
        } catch (_: InterruptedException) {
        }
        thread = null
        releaseRecord()
        try {
            model?.close()
        } catch (_: Exception) {
        }
        model = null
        instance = null
        super.onDestroy()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java)
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Голосовой помощник",
                NotificationManager.IMPORTANCE_LOW,
            )
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(text: String): Notification {
        val pi = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("Голосовой помощник")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }
}
