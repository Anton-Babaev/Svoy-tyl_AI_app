package ru.svoytil.agent.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.util.Base64
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.vosk.Model
import org.vosk.Recognizer
import ru.svoytil.agent.MainActivity
import ru.svoytil.agent.R
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.AssistantChatRequest
import ru.svoytil.agent.data.NarrateRequest
import ru.svoytil.agent.data.NarrateResponse
import ru.svoytil.agent.data.TtsRequest
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.sqrt

/**
 * Голосовой помощник «Вениамин Евгеньевич»: офлайн wake-word + голосовой диалог.
 * Работает в foreground-сервисе (тип microphone), без открытия приложения.
 * Поток: кодовое слово → приветствие голосом → запись (стоп по паузе) →
 * распознавание → ответ агента → озвучка → снова слушает.
 */
class WakeWordService : Service() {

    companion object {
        const val WAKE_WORD = "вениамин евгеньевич"
        private const val GRAMMAR = """["вениамин евгеньевич", "[unk]"]"""
        private const val CHANNEL_ID = "wake_word"
        private const val NOTIF_ID = 4242

        @Volatile
        private var instance: WakeWordService? = null

        @Volatile
        var lastHeard: String = ""
            private set

        @Volatile
        var lastError: String? = null
            private set

        fun isRunning(): Boolean = instance != null

        fun isInDialogue(): Boolean = instance?.dialogueActive == true

        /** Остановить текущий диалог и вернуться к прослушиванию кодового слова. */
        fun stopDialogue() {
            instance?.dialogueActive = false
        }

        fun pauseListening() {
            instance?.paused = true
        }

        fun resumeListening() {
            instance?.paused = false
        }
    }

    private var thread: Thread? = null

    @Volatile
    private var running = false

    @Volatile
    private var paused = false

    @Volatile
    private var dialogueActive = false

    private var audioRecord: AudioRecord? = null
    private var model: Model? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        createChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val text = if (WakeWordPrefs.notifications(this)) "Слушаю «Вениамин Евгеньевич»…" else "Помощник работает"
        startForegroundCompat(buildNotification(text))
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
                            lastError = "Микрофон недоступен"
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
                        val hit = accepted && text.contains("вениамин") && text.contains("евгеньевич")
                        if (hit) {
                            releaseRecord() // освобождаем микрофон для записи команды
                            updateNotification("Слушаю вас…")
                            runDialogue()
                            updateNotification("Слушаю «Вениамин Евгеньевич»…")
                            Thread.sleep(800)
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

    /** Один сеанс диалога: приветствие → запись → ответ → … пока пользователь не завершит. */
    private fun runDialogue() {
        dialogueActive = true
        try {
            // Приветствие
            val greet = try {
                runBlocking { ApiClient.api.assistantGreet(jokes = WakeWordPrefs.jokes(this@WakeWordService)) }
            } catch (_: Exception) {
                null
            }
            if (greet?.audio != null) playBase64(greet.audio)

            while (running && dialogueActive) {
                val wav = recordUntilSilence()
                if (wav.isEmpty()) continue
                val text = transcribe(wav)
                lastHeard = text
                if (text.isBlank()) continue  // просто ждём дальше, не перебивая
                if (isStopCommand(text)) {
                    // завершение сессии: сбрасываем контекст диалога (память save_memory сохраняется)
                    runBlocking {
                        try {
                            ApiClient.api.assistantReset()
                        } catch (_: Exception) {
                        }
                    }
                    speakText("До связи, Антон Витальевич.")
                    break
                }
                val resp = try {
                    runBlocking { ApiClient.api.assistantChat(AssistantChatRequest(text)) }
                } catch (_: Exception) {
                    null
                }
                if (resp == null) {
                    speakText("Простите, что-то пошло не так.")
                } else {
                    if (!resp.presentationSlides.isNullOrEmpty()) {
                        presentSlides(resp.presentationSlides, resp.presentationAuthors ?: "")
                    } else if (resp.audio != null) {
                        playBase64(resp.audio)
                    }
                    if (!resp.callPhone.isNullOrBlank()) {
                        placeCall(resp.callPhone)
                    } else if (!resp.callName.isNullOrBlank()) {
                        placeCallByName(resp.callName)
                    }
                    if (resp.openApp == true) {
                        openApp()
                    }
                }
            }
        } catch (_: Exception) {
        } finally {
            dialogueActive = false
        }
    }

    private fun transcribe(wav: ByteArray): String {
        return try {
            val part = MultipartBody.Part.createFormData(
                "file",
                "voice.wav",
                wav.toRequestBody("audio/wav".toMediaTypeOrNull()),
            )
            runBlocking { ApiClient.api.transcribe(part).text?.trim().orEmpty() }
        } catch (_: Exception) {
            ""
        }
    }

    private fun speakText(text: String) {
        try {
            val body = runBlocking { ApiClient.api.assistantTts(TtsRequest(text)) }
            playBytes(body.bytes())
        } catch (_: Exception) {
        }
    }

    private fun placeCall(phone: String) {
        val number = phone.trim()
        if (number.isEmpty()) return
        try {
            val intent = Intent(Intent.ACTION_CALL, Uri.parse("tel:$number"))
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (_: Exception) {
            try {
                val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
            } catch (_: Exception) {
            }
        }
    }

    /** Ищет контакт в локальной книге телефона и звонит. */
    private fun placeCallByName(name: String) {
        val phone = findLocalPhone(name)
        if (phone != null) {
            placeCall(phone)
        } else {
            speakText("Не нашёл контакт «$name» в телефонной книге.")
        }
    }

    private fun findLocalPhone(name: String): String? {
        val uri = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        val res = contentResolver.query(
            uri,
            arrayOf(
                android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER,
                android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ),
            null,
            null,
            null,
        ) ?: return null
        val words = name.lowercase().split(" ").filter { it.length >= 2 }
        return res.use { cursor ->
            val nameIdx = cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val numIdx = cursor.getColumnIndex(android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER)
            var found: String? = null
            while (cursor.moveToNext()) {
                val display = cursor.getString(nameIdx) ?: continue
                val lower = display.lowercase()
                if (words.isNotEmpty() && words.all { lower.contains(it) }) {
                    found = cursor.getString(numIdx)
                    break
                }
            }
            found
        }
    }

    /** Открывает приложение (best-effort). */
    private fun openApp() {
        try {
            val intent = Intent(this, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
            startActivity(intent)
        } catch (_: Exception) {
        }
    }

    /** Озвучивает презентацию: готовит речь каждого слайда и озвучивает; следующий слайд готовится заранее. */
    private fun presentSlides(slides: List<String>, authors: String) {
        var next: NarrateResponse? = null
        for (i in slides.indices) {
            if (!running || !dialogueActive) break
            val current = next ?: narrate(slides[i], authors)
            val playback = if (current?.audio != null) startPlaybackAsync(decodeB64(current.audio)) else null
            // пока играет текущий слайд — готовим речь следующего
            next = if (i + 1 < slides.size) narrate(slides[i + 1], authors) else null
            if (playback != null) {
                try {
                    playback.first.await(120, TimeUnit.SECONDS)
                } catch (_: InterruptedException) {
                }
                try {
                    Thread.sleep(120)
                } catch (_: InterruptedException) {
                }
            }
            if (playback?.second?.get() == true) break // перебили голосом — останавливаемся
            if (i + 1 < slides.size && listenForStop(2000)) break
        }
        if (dialogueActive) speakText("Презентация завершена.")
    }

    private fun narrate(text: String, authors: String): NarrateResponse? {
        return try {
            runBlocking { ApiClient.api.assistantNarrate(NarrateRequest(text, authors.ifBlank { null })) }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeB64(b64: String?): ByteArray {
        return try {
            if (b64.isNullOrEmpty()) ByteArray(0) else Base64.decode(b64, Base64.DEFAULT)
        } catch (_: Exception) {
            ByteArray(0)
        }
    }

    /** Запускает воспроизведение mp3 с перебиванием: слушает «стоп»/«хватит»/кодовое слово и останавливает. */
    private fun startPlaybackAsync(bytes: ByteArray): Pair<CountDownLatch, java.util.concurrent.atomic.AtomicBoolean>? {
        if (bytes.isEmpty()) return null
        val f = File(cacheDir, "assistant_tts.mp3")
        f.writeBytes(bytes)
        val mp = MediaPlayer()
        try {
            mp.setDataSource(f.absolutePath)
            mp.prepare()
        } catch (_: Exception) {
            try {
                mp.release()
            } catch (_: Exception) {
            }
            return null
        }
        val done = CountDownLatch(1)
        val interrupted = java.util.concurrent.atomic.AtomicBoolean(false)

        val listener = Thread {
            try {
                val m = model
                if (m != null) {
                    val sampleRate = 16000
                    val minBuf = AudioRecord.getMinBufferSize(
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                    )
                    val bufSize = maxOf(minBuf, 4096)
                    val rec = AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        bufSize * 2,
                    )
                    if (rec.state == AudioRecord.STATE_INITIALIZED) {
                        rec.startRecording()
                        // Только кодовое слово и только финальный результат — иначе эхо речи
                        // самого помощника даёт ложные срабатывания.
                        val recognizer = Recognizer(m, 16000.0f, """["вениамин евгеньевич", "[unk]"]""")
                        val buf = ByteArray(bufSize)
                        while (done.count > 0 && running) {
                            val n = try {
                                rec.read(buf, 0, buf.size)
                            } catch (_: Exception) {
                                -1
                            }
                            if (n <= 0) continue
                            val accepted = try {
                                recognizer.acceptWaveForm(buf, n)
                            } catch (_: Exception) {
                                false
                            }
                            if (!accepted) continue // игнорируем частичные результаты
                            val text = try {
                                org.json.JSONObject(recognizer.result).optString("text", "")
                            } catch (_: Exception) {
                                ""
                            }
                            if (text.contains("вениамин")) {
                                interrupted.set(true)
                                try {
                                    mp.stop()
                                } catch (_: Exception) {
                                }
                                try {
                                    mp.release()
                                } catch (_: Exception) {
                                }
                                done.countDown()
                                break
                            }
                        }
                        try {
                            rec.stop()
                        } catch (_: Exception) {
                        }
                        try {
                            rec.release()
                        } catch (_: Exception) {
                        }
                        try {
                            recognizer.close()
                        } catch (_: Exception) {
                        }
                    } else {
                        try {
                            rec.release()
                        } catch (_: Exception) {
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        listener.isDaemon = true
        listener.start()

        mp.setOnCompletionListener {
            done.countDown()
            try {
                it.release()
            } catch (_: Exception) {
            }
        }
        mp.setOnErrorListener { _, _, _ ->
            done.countDown()
            true
        }
        mp.start()
        return Pair(done, interrupted)
    }

    private fun playBytesInterruptible(bytes: ByteArray): Boolean {
        val p = startPlaybackAsync(bytes) ?: return false
        try {
            p.first.await(90, TimeUnit.SECONDS)
        } catch (_: InterruptedException) {
        }
        try {
            Thread.sleep(120)
        } catch (_: InterruptedException) {
        }
        return p.second.get()
    }

    /** Коротко слушает «стоп»/«пауза»/кодовое слово. Возвращает true, если надо остановиться. */
    private fun listenForStop(durationMs: Int): Boolean {
        val m = model ?: return false
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufSize = maxOf(minBuf, 4096)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize * 2,
            )
        } catch (_: Exception) {
            return false
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return false
        }
        rec.startRecording()
        val recognizer = try {
            Recognizer(m, 16000.0f, """["стоп", "пауза", "вениамин евгеньевич", "[unk]"]""")
        } catch (_: Exception) {
            rec.stop()
            rec.release()
            return false
        }
        val buf = ByteArray(bufSize)
        val deadline = System.currentTimeMillis() + durationMs
        var stop = false
        while (running && System.currentTimeMillis() < deadline) {
            val n = try {
                rec.read(buf, 0, buf.size)
            } catch (_: Exception) {
                -1
            }
            if (n <= 0) continue
            val accepted = try {
                recognizer.acceptWaveForm(buf, n)
            } catch (_: Exception) {
                false
            }
            val text = try {
                org.json.JSONObject(if (accepted) recognizer.result else recognizer.partialResult)
                    .optString(if (accepted) "text" else "partial", "")
            } catch (_: Exception) {
                ""
            }
            if (text.isNotBlank() && (text.contains("стоп") || text.contains("пауз") || text.contains("вениамин"))) {
                stop = true
                break
            }
        }
        try {
            rec.stop()
        } catch (_: Exception) {
        }
        try {
            rec.release()
        } catch (_: Exception) {
        }
        try {
            recognizer.close()
        } catch (_: Exception) {
        }
        return stop
    }

    private fun playBase64(b64: String?) {
        val b = b64 ?: return
        try {
            playBytesInterruptible(Base64.decode(b, Base64.DEFAULT))
        } catch (_: Exception) {
        }
    }

    private fun playBytes(bytes: ByteArray) {
        playBytesInterruptible(bytes)
    }

    /** Запись до паузы (тишины). Возвращает WAV или пустой массив, если речи не было. */
    private fun recordUntilSilence(maxSeconds: Int = 30): ByteArray {
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val bufSize = maxOf(minBuf, 4096)
        val rec = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize * 2,
            )
        } catch (_: Exception) {
            return ByteArray(0)
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return ByteArray(0)
        }
        val pcm = ByteArrayOutputStream()
        val buf = ByteArray(bufSize)
        rec.startRecording()
        val pauseMs = WakeWordPrefs.pauseMs(this)
        val chunkMs = bufSize * 1000 / (sampleRate * 2)
        var silenceMs = 0
        var totalMs = 0
        var speechMs = 0
        val silenceThreshold = 700
        while (running && totalMs < maxSeconds * 1000) {
            val n = try {
                rec.read(buf, 0, buf.size)
            } catch (_: Exception) {
                -1
            }
            if (n <= 0) continue
            pcm.write(buf, 0, n)
            val rms = rms(buf, n)
            if (rms >= silenceThreshold) {
                speechMs += chunkMs
                silenceMs = 0
            } else {
                silenceMs += chunkMs
            }
            totalMs += chunkMs
            // стоп: была реальная речь (>= 300 мс) и наступила пауза
            if (speechMs >= 300 && silenceMs >= pauseMs) break
        }
        try {
            rec.stop()
        } catch (_: Exception) {
        }
        try {
            rec.release()
        } catch (_: Exception) {
        }
        if (speechMs < 300) return ByteArray(0)
        return buildWav(pcm.toByteArray(), sampleRate, 1, 16)
    }

    private fun rms(buf: ByteArray, n: Int): Int {
        var sum = 0L
        var count = 0
        var i = 0
        while (i + 1 < n) {
            val s = ((buf[i + 1].toInt() shl 8) or (buf[i].toInt() and 0xFF)).toShort().toInt()
            sum += s.toLong() * s
            count++
            i += 2
        }
        if (count == 0) return 0
        return sqrt(sum.toDouble() / count).toInt()
    }

    private fun buildWav(data: ByteArray, rate: Int, channels: Int, bits: Int): ByteArray {
        val len = data.size
        val out = ByteArray(44 + len)
        out[0] = 'R'.code.toByte(); out[1] = 'I'.code.toByte()
        out[2] = 'F'.code.toByte(); out[3] = 'F'.code.toByte()
        putInt(out, 4, 36 + len)
        out[8] = 'W'.code.toByte(); out[9] = 'A'.code.toByte()
        out[10] = 'V'.code.toByte(); out[11] = 'E'.code.toByte()
        out[12] = 'f'.code.toByte(); out[13] = 'm'.code.toByte()
        out[14] = 't'.code.toByte(); out[15] = ' '.code.toByte()
        putInt(out, 16, 16)
        putShort(out, 20, 1)
        putShort(out, 22, channels)
        putInt(out, 24, rate)
        putInt(out, 28, rate * channels * bits / 8)
        putShort(out, 32, channels * bits / 8)
        putShort(out, 34, bits)
        out[36] = 'd'.code.toByte(); out[37] = 'a'.code.toByte()
        out[38] = 't'.code.toByte(); out[39] = 'a'.code.toByte()
        putInt(out, 40, len)
        System.arraycopy(data, 0, out, 44, len)
        return out
    }

    private fun putInt(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v shr 8) and 0xFF).toByte()
        b[off + 2] = ((v shr 16) and 0xFF).toByte()
        b[off + 3] = ((v shr 24) and 0xFF).toByte()
    }

    private fun putShort(b: ByteArray, off: Int, v: Int) {
        b[off] = (v and 0xFF).toByte()
        b[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun isStopCommand(text: String): Boolean {
        val t = text.lowercase()
        return listOf("стоп", "спасибо", "пока", "до свидания", "хватит", "заверши", "до связи").any { t.contains(it) }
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

    private fun updateNotification(text: String) {
        if (!WakeWordPrefs.notifications(this)) return
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.notify(NOTIF_ID, buildNotification(text))
        } catch (_: Exception) {
        }
    }

    override fun onDestroy() {
        running = false
        dialogueActive = false
        try {
            thread?.join(1500)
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
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Голосовой помощник", NotificationManager.IMPORTANCE_LOW),
            )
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
            .setContentTitle("Вениамин Евгеньевич")
            .setContentText(text)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .setContentIntent(pi)
            .build()
    }
}
