package ru.svoytil.agent.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.DocumentDto
import java.io.File

/** Раздел «Документы»: загрузка/скачивание/удаление файлов (хранение на сервере). */
@Composable
fun DocumentsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var docs by remember { mutableStateOf<List<DocumentDto>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            try {
                docs = withContext(Dispatchers.IO) { ApiClient.api.documents() }
                error = null
            } catch (e: Exception) {
                error = e.message
            } finally {
                loaded = true
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    val name = queryDisplayName(context, uri) ?: "document"
                    val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                    if (bytes != null) {
                        val part = MultipartBody.Part.createFormData(
                            "file",
                            name,
                            bytes.toRequestBody(mime.toMediaTypeOrNull()),
                        )
                        withContext(Dispatchers.IO) { ApiClient.api.uploadDocument(part) }
                        reload()
                    }
                } catch (e: Exception) {
                    error = e.message
                } finally {
                    busy = false
                }
            }
        }
    }

    fun download(doc: DocumentDto) {
        scope.launch {
            try {
                val body = withContext(Dispatchers.IO) { ApiClient.api.downloadDocument(doc.id) }
                val f = File(context.cacheDir, doc.filename ?: "document")
                f.writeBytes(body.bytes())
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, doc.mimeType ?: "application/octet-stream")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    fun delete(doc: DocumentDto) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { ApiClient.api.deleteDocument(doc.id) }
                reload()
            } catch (e: Exception) {
                error = e.message
            }
        }
    }

    LaunchedEffect(Unit) { reload() }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Назад") }
            Text(
                "Документы",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { picker.launch("*/*") },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(if (busy) "Загрузка…" else "＋ Загрузить документ")
        }
        Spacer(Modifier.height(12.dp))
        if (error != null) {
            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (!loaded) {
            CircularProgressIndicator()
        } else if (docs.isEmpty()) {
            Text("Нет документов", color = MaterialTheme.colorScheme.outline)
        } else {
            docs.forEach { doc ->
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                    Row(
                        Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(doc.filename ?: "document", style = MaterialTheme.typography.titleSmall)
                            Text(
                                formatSize(doc.sizeBytes ?: 0),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                        TextButton(onClick = { download(doc) }) { Text("Открыть") }
                        TextButton(onClick = { delete(doc) }) { Text("🗑") }
                    }
                }
            }
        }
        Spacer(Modifier.height(72.dp))
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? {
    var name: String? = null
    try {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            val idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (idx >= 0 && c.moveToFirst()) name = c.getString(idx)
        }
    } catch (_: Exception) {
    }
    return name
}

private fun formatSize(bytes: Int): String = when {
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)} МБ"
    bytes >= 1024 -> "${bytes / 1024} КБ"
    else -> "$bytes Б"
}
