package ru.svoytil.agent.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.service.WakeWordService
import java.io.ByteArrayOutputStream

/**
 * Кнопка Push-to-Talk: держим — идёт непрерывная запись (тишина не обрывает),
 * отпускаем — WAV уходит на сервер, распознанный текст с пунктуацией
 * возвращается через [onText] и вставляется в поле.
 */
@Composable
fun PttVoiceButton(
    enabled: Boolean,
    onText: (String) -> Unit,
    onError: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recorder = remember { VoiceRecorder() }
    var recording by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    val hasPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED

    DisposableEffect(Unit) {
        onDispose { recorder.cancel() }
    }

    fun stopAndTranscribe() {
        val wav = recorder.stop()
        // микрофон освобождён — возвращаем прослушивание кодового слова
        WakeWordService.resumeListening()
        // меньше ~0.15 c звука — не отправляем
        if (wav.size <= 44 + 4000) {
            return
        }
        scope.launch {
            busy = true
            try {
                val part = MultipartBody.Part.createFormData(
                    "file",
                    "voice.wav",
                    wav.toRequestBody("audio/wav".toMediaTypeOrNull()),
                )
                val resp = withContext(Dispatchers.IO) { ApiClient.api.transcribe(part) }
                val text = resp.text?.trim().orEmpty()
                if (text.isNotEmpty()) onText(text) else onError("Не удалось распознать речь")
            } catch (e: Exception) {
                onError(e.message ?: "Ошибка распознавания")
            } finally {
                busy = false
            }
        }
    }

    val bg = when {
        busy -> Color(0xFFDCE7E8)
        recording -> Color(0xFFD32F2F)
        else -> MaterialTheme.colorScheme.surface
    }
    val fg = when {
        recording -> Color.White
        busy -> Color(0xFF05394E)
        else -> MaterialTheme.colorScheme.onSurface
    }
    val label = when {
        busy -> "Распознаю…"
        recording -> "● Говорите…"
        else -> "🎤 Удерживайте"
    }

    Box(
        modifier
            .clip(RoundedCornerShape(24.dp))
            .background(bg)
            .pointerInput(enabled, busy, hasPermission) {
                if (!enabled || busy) return@pointerInput
                detectTapGestures(
                    onPress = {
                        if (!hasPermission) {
                            onError("Нет доступа к микрофону")
                            return@detectTapGestures
                        }
                        // освобождаем микрофон от wake-word на время записи
                        WakeWordService.pauseListening()
                        if (!recorder.start()) {
                            WakeWordService.resumeListening()
                            onError("Не удалось начать запись")
                            return@detectTapGestures
                        }
                        recording = true
                        tryAwaitRelease()
                        recording = false
                        stopAndTranscribe()
                    },
                )
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, style = MaterialTheme.typography.labelLarge)
    }
}

/** Непрерывная запись PCM 16 кГц / моно / 16 бит и упаковка в WAV. */
private class VoiceRecorder {
    private val pcm = ByteArrayOutputStream()
    @Volatile private var running = false
    private var record: AudioRecord? = null
    private var thread: Thread? = null
    private val sampleRate = 16000

    fun start(): Boolean {
        cancel()
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBuf <= 0) return false
        val bufSize = maxOf(minBuf, 4096)
        return try {
            val rec = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                bufSize * 2,
            )
            if (rec.state != AudioRecord.STATE_INITIALIZED) {
                rec.release()
                return false
            }
            pcm.reset()
            running = true
            rec.startRecording()
            record = rec
            thread = Thread {
                val buf = ByteArray(bufSize)
                while (running) {
                    val n = try {
                        rec.read(buf, 0, buf.size)
                    } catch (_: Exception) {
                        -1
                    }
                    if (n > 0) pcm.write(buf, 0, n) else if (n < 0) break
                }
            }.also { it.start() }
            true
        } catch (e: Exception) {
            cancel()
            false
        }
    }

    fun stop(): ByteArray {
        running = false
        try {
            thread?.join(1500)
        } catch (_: InterruptedException) {
        }
        thread = null
        try {
            record?.stop()
        } catch (_: Exception) {
        }
        try {
            record?.release()
        } catch (_: Exception) {
        }
        record = null
        return buildWav(pcm.toByteArray(), sampleRate, 1, 16)
    }

    fun cancel() {
        running = false
        thread = null
        try {
            record?.stop()
        } catch (_: Exception) {
        }
        try {
            record?.release()
        } catch (_: Exception) {
        }
        record = null
        pcm.reset()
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
        putShort(out, 20, 1) // PCM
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
}
