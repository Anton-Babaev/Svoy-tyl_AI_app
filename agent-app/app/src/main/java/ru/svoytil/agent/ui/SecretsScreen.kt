package ru.svoytil.agent.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import ru.svoytil.agent.data.SecretItem
import ru.svoytil.agent.data.SecretsStore

/** Раздел «Секреты»: доступ по отпечатку пальца, шифрованное локальное хранилище. */
@Composable
fun SecretsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val store = remember { SecretsStore(context) }
    var unlocked by remember { mutableStateOf(false) }
    var items by remember { mutableStateOf<List<SecretItem>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SecretItem?>(null) }

    fun unlock() {
        unlockWithBiometrics(
            context,
            onSuccess = {
                unlocked = true
                error = null
                items = store.load()
            },
            onError = { error = it },
        )
    }

    LaunchedEffect(Unit) {
        if (!unlocked) unlock()
    }

    if (!unlocked) {
        LockedScreen(error = error, onBack = onBack, onUnlock = { unlock() })
        return
    }

    if (adding) {
        SecretEditForm(
            initial = null,
            onSave = { title, value, note ->
                items = store.add(title, value, note)
                adding = false
            },
            onCancel = { adding = false },
        )
        return
    }

    val current = editing
    if (current != null) {
        SecretEditForm(
            initial = current,
            onSave = { title, value, note ->
                items = store.update(current.copy(title = title, value = value, note = note))
                editing = null
            },
            onDelete = {
                items = store.delete(current.id)
                editing = null
            },
            onCancel = { editing = null },
        )
        return
    }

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
                "Секреты",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Spacer(Modifier.height(8.dp))
        Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
            Text("＋ Добавить")
        }
        Spacer(Modifier.height(12.dp))
        if (items.isEmpty()) {
            Text(
                "Пока нет сохранённых секретов. Нажмите «Добавить».",
                color = MaterialTheme.colorScheme.outline,
            )
        } else {
            items.forEach { item ->
                SecretCard(item) { editing = item }
            }
        }
        Spacer(Modifier.height(72.dp))
    }
}

@Composable
private fun LockedScreen(error: String?, onBack: () -> Unit, onUnlock: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Назад") }
        }
        Spacer(Modifier.weight(1f))
        Text("🔒", style = MaterialTheme.typography.displayLarge)
        Spacer(Modifier.height(16.dp))
        Text("Секреты защищены", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(
            "Для доступа приложите палец к сканеру отпечатков.",
            color = MaterialTheme.colorScheme.outline,
            textAlign = TextAlign.Center,
        )
        if (!error.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(error!!, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(24.dp))
        Button(onClick = onUnlock) { Text("Разблокировать") }
        Spacer(Modifier.weight(1f))
    }
}

@Composable
private fun SecretCard(item: SecretItem, onClick: () -> Unit) {
    Card(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = Color.White),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(
                item.title.ifBlank { "Без названия" },
                style = MaterialTheme.typography.titleSmall,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "••••••••",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

@Composable
private fun SecretEditForm(
    initial: SecretItem?,
    onSave: (String, String, String) -> Unit,
    onCancel: () -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var value by remember { mutableStateOf(initial?.value ?: "") }
    var note by remember { mutableStateOf(initial?.note ?: "") }
    var showValue by remember { mutableStateOf(initial == null) }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xFF1C1B1F))
            .navigationBarsPadding(),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Color(0xFFE1ECED))
                .statusBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Box(Modifier.fillMaxWidth()) {
                TextButton(onClick = onCancel) { Text("← Назад") }
                Text(
                    if (initial == null) "Новый секрет" else "Секрет",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Название") },
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Пароль / ключ") },
                visualTransformation = if (showValue) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    TextButton(onClick = { showValue = !showValue }) {
                        Text(if (showValue) "🙈" else "👁")
                    }
                },
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Заметка") },
                minLines = 2,
            )
            Spacer(Modifier.height(16.dp))
            Button(
                onClick = { onSave(title.trim(), value.trim(), note.trim()) },
                enabled = title.isNotBlank() && value.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Сохранить") }
            if (initial != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { copyToClipboard(context, value) },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("📋 Скопировать") }
            }
            if (onDelete != null) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = onDelete, modifier = Modifier.fillMaxWidth()) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            }
            Spacer(Modifier.height(72.dp))
        }
    }
}

private fun copyToClipboard(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("secret", text))
}

private fun unlockWithBiometrics(
    context: Context,
    onSuccess: () -> Unit,
    onError: (String) -> Unit,
) {
    val activity = context as? FragmentActivity
    if (activity == null) {
        onError("Биометрия недоступна на этом экране")
        return
    }
    val manager = BiometricManager.from(context)
    when (manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)) {
        BiometricManager.BIOMETRIC_SUCCESS -> Unit
        BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE -> {
            onError("На телефоне нет сканера отпечатков")
            return
        }
        BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE -> {
            onError("Сканер отпечатков недоступен")
            return
        }
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
            onError("Отпечаток не настроен в системе — добавьте его в настройках телефона")
            return
        }
        else -> {
            onError("Биометрия недоступна")
            return
        }
    }

    val executor = ContextCompat.getMainExecutor(context)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                if (errorCode != BiometricPrompt.ERROR_USER_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_CANCELED &&
                    errorCode != BiometricPrompt.ERROR_NEGATIVE_BUTTON
                ) {
                    onError(errString.toString())
                }
            }
        },
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Доступ к секретам")
        .setSubtitle("Приложите палец к сканеру")
        .setNegativeButtonText("Отмена")
        .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
        .build()
    try {
        prompt.authenticate(info)
    } catch (e: Exception) {
        onError(e.message ?: "Не удалось запустить сканер отпечатков")
    }
}
