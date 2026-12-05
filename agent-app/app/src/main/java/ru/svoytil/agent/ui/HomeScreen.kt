package ru.svoytil.agent.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.AppUpdater
import ru.svoytil.agent.BuildConfig
import ru.svoytil.agent.R
import ru.svoytil.agent.ThemePrefs
import ru.svoytil.agent.ThemeState
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.ContentDraftDto
import ru.svoytil.agent.data.ContentDraftUpdateRequest
import ru.svoytil.agent.data.NewsDto
import ru.svoytil.agent.data.TokenStore
import ru.svoytil.agent.service.WakeWordModelManager
import ru.svoytil.agent.service.WakeWordPrefs
import ru.svoytil.agent.service.WakeWordService

private val LogoBlue = Color(0xFF2574A6)

/** Главная страница-дашборд + проваливание в разделы. */
@Composable
fun HomeScreen(tokenStore: TokenStore, openEventId: Long = -1L, openDay: String? = null) {
    var registered by remember { mutableStateOf(tokenStore.isRegistered) }
    var manualType by remember { mutableStateOf<String?>(null) }
    var section by remember { mutableStateOf(if (openDay != null) "calendar" else null) }

    if (!registered) {
        RegistrationForm(tokenStore = tokenStore, onRegistered = { registered = true })
        return
    }

    BackHandler(enabled = section != null || manualType != null) {
        if (manualType != null) manualType = null else section = null
    }

    if (manualType != null) {
        ManualCreateScreen(
            type = manualType!!,
            onBack = { manualType = null },
            onGenerated = { manualType = null; section = "approval" },
        )
        return
    }

    when (section) {
        "approval" -> ApprovalSection(onBack = { section = null })
        "calendar" -> CalendarScreen(openEventId = openEventId, openDay = openDay, onBack = { section = null })
        "contacts" -> ContactsScreen(onBack = { section = null })
        "secrets" -> SecretsScreen(onBack = { section = null })
        "assistant_settings" -> AssistantSettingsSection(onOpenSection = { section = it }, onBack = { section = null })
        "documents" -> DocumentsScreen(onBack = { section = null })
        "dialogue" -> DialogueScreen(onBack = { section = null })
        "features" -> FeaturesScreen(onBack = { section = null })
        else -> Dashboard(onOpenSection = { section = it }, onManualCreate = { manualType = it })
    }
}

@Composable
private fun Dashboard(onOpenSection: (String) -> Unit, onManualCreate: (String) -> Unit) {
    var pendingCount by remember { mutableStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            val news = withContext(Dispatchers.IO) { ApiClient.api.pendingNews() }
            val drafts = withContext(Dispatchers.IO) { ApiClient.api.pendingContentDrafts() }
            pendingCount = news.size + drafts.size
        } catch (e: Exception) {
            // счётчик не критичен
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
    ) {
        // Логотип по центру + гамбургер-меню справа сверху
        Box(
            Modifier.fillMaxWidth().padding(top = 4.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.logo),
                contentDescription = "Логотип",
                modifier = Modifier.size(256.dp).align(Alignment.Center),
            )
            Box(Modifier.align(Alignment.TopEnd)) {
                TextButton(onClick = { menuExpanded = true }) {
                    Text("☰", fontSize = 24.sp, color = LogoBlue)
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text("Календарь") },
                        onClick = { menuExpanded = false; onOpenSection("calendar") },
                    )
                    DropdownMenuItem(
                        text = { Text("Секреты") },
                        onClick = { menuExpanded = false; onOpenSection("secrets") },
                    )
                    DropdownMenuItem(
                        text = { Text("Документы") },
                        onClick = { menuExpanded = false; onOpenSection("documents") },
                    )
                    DropdownMenuItem(
                        text = { Text("Диалог с помощником") },
                        onClick = { menuExpanded = false; onOpenSection("dialogue") },
                    )
                    DropdownMenuItem(
                        text = { Text("Настройки") },
                        onClick = { menuExpanded = false; onOpenSection("assistant_settings") },
                    )
                }
            }
        }

        // Поиск — сверху
        SearchScreen()

        SectionDivider()

        // На согласовании (кнопка со счётчиком)
        Column(Modifier.padding(horizontal = 16.dp)) {
            Button(
                onClick = { onOpenSection("approval") },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = LogoBlue),
            ) {
                Text(if (pendingCount > 0) "На согласовании ($pendingCount)" else "На согласовании")
            }
        }

        SectionDivider()

        // Добавить на сайт (кнопка с выбором типа)
        Column(Modifier.padding(horizontal = 16.dp)) {
            Button(
                onClick = { showAddDialog = true },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = LogoBlue),
            ) {
                Text("Добавить на сайт")
            }
        }

        SectionDivider()

        // Контакты (кнопка)
        Column(Modifier.padding(horizontal = 16.dp)) {
            Button(
                onClick = { onOpenSection("contacts") },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = LogoBlue),
            ) {
                Text("Контакты")
            }
        }

        SectionDivider()

        // Голосовой помощник «Вениамин Евгеньевич» — в самый низ
        WakeWordToggle()

        Spacer(Modifier.height(24.dp))
    }

    if (showAddDialog) {
        AddSiteDialog(
            onDismiss = { showAddDialog = false },
            onPick = { type -> showAddDialog = false; onManualCreate(type) },
        )
    }
}

@Composable
private fun WakeWordToggle() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var enabled by remember { mutableStateOf(WakeWordService.isRunning()) }
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var heard by remember { mutableStateOf("") }

    // После открытия приложения: если помощник был включён — автоматически возобновляем сервис
    LaunchedEffect(Unit) {
        if (WakeWordPrefs.isEnabled(context) &&
            !WakeWordService.isRunning() &&
            WakeWordModelManager.isReady(context)
        ) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, WakeWordService::class.java),
                )
            } catch (_: Exception) {
            }
        }
    }

    // Периодически читаем состояние сервиса (модель/ошибка/что услышал)
    LaunchedEffect(Unit) {
        while (true) {
            enabled = WakeWordService.isRunning()
            heard = WakeWordService.lastHeard
            WakeWordService.lastError?.let { error = it }
            kotlinx.coroutines.delay(700)
        }
    }

    Column(Modifier.padding(horizontal = 16.dp)) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Голосовой помощник «Вениамин Евгеньевич»", style = MaterialTheme.typography.titleSmall)
                Text(
                    when {
                        downloading -> "Загрузка модели… $progress%"
                        enabled -> "Слушаю микрофон"
                        else -> "Выключен"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                if (enabled && heard.isNotBlank()) {
                    Text(
                        "Слышу: $heard",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Switch(
                checked = enabled || downloading,
                enabled = !downloading,
                onCheckedChange = { on ->
                    if (on) {
                        scope.launch {
                            error = null
                            val hasOverlay = Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                                Settings.canDrawOverlays(context)
                            if (!hasOverlay) {
                                error = "Разрешите «Поверх других приложений» и включите снова"
                                try {
                                    context.startActivity(
                                        Intent(
                                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                            Uri.parse("package:${context.packageName}"),
                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                    )
                                } catch (_: Exception) {
                                }
                            } else {
                                if (!WakeWordModelManager.isReady(context)) {
                                    downloading = true
                                    progress = 0
                                    try {
                                        WakeWordModelManager.downloadAndExtract(context) { progress = it }
                                    } catch (e: Exception) {
                                        error = "Не удалось скачать модель: ${e.message}"
                                    } finally {
                                        downloading = false
                                    }
                                }
                                if (WakeWordModelManager.isReady(context)) {
                                    try {
                                        ContextCompat.startForegroundService(
                                            context,
                                            Intent(context, WakeWordService::class.java),
                                        )
                                        WakeWordPrefs.setEnabled(context, true)
                                        enabled = true
                                    } catch (e: Exception) {
                                        error = e.message
                                    }
                                }
                            }
                        }
                    } else {
                        context.stopService(Intent(context, WakeWordService::class.java))
                        WakeWordPrefs.setEnabled(context, false)
                        enabled = false
                    }
                },
            )
        }
        if (downloading) {
            Spacer(Modifier.height(6.dp))
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (error != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                error!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Экран настроек голосового помощника. */
@Composable
private fun AssistantSettingsSection(onOpenSection: (String) -> Unit, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pauseMs by remember { mutableStateOf(WakeWordPrefs.pauseMs(context)) }
    var jokes by remember { mutableStateOf(WakeWordPrefs.jokes(context)) }
    var notifications by remember { mutableStateOf(WakeWordPrefs.notifications(context)) }
    var updateState by remember { mutableStateOf("checking") } // checking | available | uptodate
    var updateProgress by remember { mutableIntStateOf(-1) }
    var updateError by remember { mutableStateOf<String?>(null) }

    fun checkUpdates() {
        scope.launch {
            updateState = "checking"
            updateError = null
            try {
                updateState = if (AppUpdater.isUpdateAvailable()) "available" else "uptodate"
            } catch (e: Exception) {
                updateError = e.message
                updateState = "uptodate"
            }
        }
    }

    LaunchedEffect(Unit) { checkUpdates() }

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
                "Настройки",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Spacer(Modifier.height(8.dp))

        SettingRow("Кодовое слово", "Вениамин Евгеньевич")
        SettingRow("Голос", WakeWordPrefs.voice(context))
        SettingRow("Статус", if (WakeWordService.isRunning()) "слушает" else "выключен")

        Spacer(Modifier.height(16.dp))
        Text(
            "Пауза до окончания фразы: ${pauseMs / 1000.0} с",
            style = MaterialTheme.typography.titleSmall,
        )
        Slider(
            value = pauseMs.toFloat(),
            onValueChange = {
                pauseMs = it.toInt()
                WakeWordPrefs.setPauseMs(context, pauseMs)
            },
            valueRange = 800f..3000f,
        )

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Шутки в приветствии", style = MaterialTheme.typography.titleSmall)
            Switch(
                checked = jokes,
                onCheckedChange = {
                    jokes = it
                    WakeWordPrefs.setJokes(context, it)
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Уведомления помощника", style = MaterialTheme.typography.titleSmall)
            Switch(
                checked = notifications,
                onCheckedChange = {
                    notifications = it
                    WakeWordPrefs.setNotifications(context, it)
                },
            )
        }

        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("Тёмная тема", style = MaterialTheme.typography.titleSmall)
            Switch(
                checked = ThemeState.dark,
                onCheckedChange = {
                    ThemeState.dark = it
                    ThemePrefs.setDark(context, it)
                },
            )
        }

        Spacer(Modifier.height(16.dp))
        Text(
            "Память (факты, презентации, контекст диалога) хранится на вашем сервере и не уходит в чужие облака.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.outline,
        )

        Spacer(Modifier.height(16.dp))
        OutlinedButton(
            onClick = { onOpenSection("features") },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text("✨ Фичи — что поправить/добавить")
        }

        Spacer(Modifier.height(20.dp))
        Text("Обновление приложения", style = MaterialTheme.typography.titleSmall)
        SettingRow("Текущая версия", BuildConfig.VERSION_NAME)

        when (updateState) {
            "available" -> {
                if (updateProgress >= 0) {
                    Spacer(Modifier.height(8.dp))
                    LinearProgressIndicator(
                        progress = { updateProgress / 100f },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Скачивание… $updateProgress%",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                updateProgress = 0
                                updateError = null
                                try {
                                    AppUpdater.downloadAndInstall(context) { p -> updateProgress = p }
                                } catch (e: Exception) {
                                    updateProgress = -1
                                    updateError = e.message
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Скачать обновление") }
                }
            }
            "checking" -> Text(
                "Проверка обновлений…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.outline,
            )
            else -> Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "Установлена последняя версия",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.outline,
                )
                TextButton(onClick = { checkUpdates() }) { Text("Проверить") }
            }
        }
        if (updateError != null) {
            Text(
                updateError!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Spacer(Modifier.height(72.dp))
    }
}

@Composable
private fun SettingRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
    }
}

/** Всплывающее окно выбора типа контента с градиентным фоном из треугольников. */
@Composable
private fun AddSiteDialog(onDismiss: () -> Unit, onPick: (String) -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color(0x99000000))
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(20.dp)),
            ) {
                Image(
                    painter = painterResource(R.drawable.dialog_bg),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.matchParentSize(),
                )
                Column(Modifier.padding(20.dp)) {
                    Text(
                        "Что добавить на сайт?",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White,
                    )
                    Spacer(Modifier.height(10.dp))
                    listOf(
                        "news" to "Новость",
                        "event" to "Мероприятие",
                        "measure" to "Мера поддержки",
                        "employee" to "Сотрудник",
                        "partner" to "Ключевой партнёр",
                    ).forEach { (type, label) ->
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xE6FFFFFF))
                                .clickable { onPick(type) }
                                .padding(vertical = 12.dp, horizontal = 14.dp),
                        ) {
                            Text(label, style = MaterialTheme.typography.bodyLarge, color = Color(0xFF05394E))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) {
                        Text("Отмена", color = Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun AddSiteButton(label: String, onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(label, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Start)
    }
}

@Composable
private fun SectionDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .height(1.dp)
            .background(Color(0xFFE0E0E0))
    )
}

/** Все согласования в одном разделе, разбиты по типу. */
@Composable
private fun ApprovalSection(onBack: () -> Unit) {
    var news by remember { mutableStateOf<List<NewsDto>>(emptyList()) }
    var drafts by remember { mutableStateOf<List<ContentDraftDto>>(emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var selectedNews by remember { mutableStateOf<NewsDto?>(null) }
    var selectedDraft by remember { mutableStateOf<ContentDraftDto?>(null) }
    val scope = rememberCoroutineScope()

    fun reload() {
        scope.launch {
            try {
                news = withContext(Dispatchers.IO) { ApiClient.api.pendingNews() }
                drafts = withContext(Dispatchers.IO) { ApiClient.api.pendingContentDrafts() }
                error = null
            } catch (e: Exception) {
                error = e.message
            } finally {
                loaded = true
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
            .padding(16.dp)
    ) {
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Назад") }
        }
        Spacer(Modifier.height(8.dp))

        if (!loaded) {
            CircularProgressIndicator()
        } else if (error != null) {
            Text("Ошибка: $error", color = MaterialTheme.colorScheme.error)
        } else {
            val events = drafts.filter { it.contentType == "event" }
            val measures = drafts.filter { it.contentType == "measure" }
            val employees = drafts.filter {
                it.contentType == "team" && (it.payload?.get("member_type") as? String) != "partner"
            }
            val partners = drafts.filter {
                it.contentType == "team" && (it.payload?.get("member_type") as? String) == "partner"
            }

            SubHeader("Новость")
            if (news.isEmpty()) EmptyHint() else news.forEach { n ->
                NewsSummaryCard(n) { selectedNews = n }
            }

            SubHeader("Мероприятие")
            if (events.isEmpty()) EmptyHint() else events.forEach { d ->
                ContentSummaryCard(d) { selectedDraft = d }
            }

            SubHeader("Мера поддержки")
            if (measures.isEmpty()) EmptyHint() else measures.forEach { d ->
                ContentSummaryCard(d) { selectedDraft = d }
            }

            SubHeader("Сотрудник")
            if (employees.isEmpty()) EmptyHint() else employees.forEach { d ->
                ContentSummaryCard(d) { selectedDraft = d }
            }

            SubHeader("Ключевой партнёр")
            if (partners.isEmpty()) EmptyHint() else partners.forEach { d ->
                ContentSummaryCard(d) { selectedDraft = d }
            }
            Spacer(Modifier.height(72.dp))
        }
    }

    if (selectedNews != null) {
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
                    .padding(16.dp)
            ) {
                TextButton(onClick = { selectedNews = null }) { Text("← Назад") }
                NewsCard(
                    selectedNews!!,
                    onChanged = { reload(); selectedNews = null },
                    onError = { error = it },
                )
                Spacer(Modifier.height(72.dp))
            }
        }
    }

    if (selectedDraft != null) {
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
                    .padding(16.dp)
            ) {
                TextButton(onClick = { selectedDraft = null }) { Text("← Назад") }
                ContentDraftEditCard(
                    selectedDraft!!,
                    onChanged = { reload(); selectedDraft = null },
                    onError = { error = it },
                )
                Spacer(Modifier.height(72.dp))
            }
        }
    }
}

@Composable
private fun SubHeader(text: String) {
    Spacer(Modifier.height(12.dp))
    Text(text, style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
}

@Composable
private fun EmptyHint() {
    Text("Нет", color = MaterialTheme.colorScheme.outline, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun NewsSummaryCard(item: NewsDto, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp)) {
            Text("📰 ${item.title}", style = MaterialTheme.typography.titleSmall)
            Text("Новость", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

private fun contentTypeLabel(d: ContentDraftDto): String {
    return when (d.contentType) {
        "event" -> "Мероприятие"
        "measure" -> "Мера поддержки"
        "team" -> if ((d.payload?.get("member_type") as? String) == "partner") "Ключевой партнёр" else "Сотрудник"
        "project" -> "Проект"
        else -> "Контент"
    }
}

private fun draftSummary(payload: Map<String, Any?>?): String {
    if (payload == null) return ""
    val parts = mutableListOf<String>()
    (payload["description"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add(it.take(90)) }
    (payload["position"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add("Должность: $it") }
    (payload["start_date"] as? String)?.takeIf { it.isNotBlank() }?.let { parts.add(it.take(16).replace('T', ' ')) }
    return parts.joinToString(" · ")
}

@Composable
private fun ContentSummaryCard(draft: ContentDraftDto, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp)) {
            Text("${contentTypeLabel(draft)}: ${draft.title}", style = MaterialTheme.typography.titleSmall)
            val s = draftSummary(draft.payload)
            if (s.isNotBlank()) {
                Text(s, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

/** Редактирование черновика контента перед публикацией. */
@Composable
private fun ContentDraftEditCard(
    draft: ContentDraftDto,
    onChanged: () -> Unit,
    onError: (String) -> Unit,
) {
    val p = draft.payload.orEmpty()
    var title by remember { mutableStateOf(draft.title ?: "") }
    var description by remember { mutableStateOf(p["description"] as? String ?: "") }
    var position by remember { mutableStateOf(p["position"] as? String ?: "") }
    var website by remember { mutableStateOf(p["website"] as? String ?: "") }
    var order by remember { mutableStateOf(p["order"] as? String ?: "") }
    var shortDescription by remember { mutableStateOf(p["short_description"] as? String ?: "") }
    var startDate by remember { mutableStateOf(p["start_date"] as? String ?: "") }
    var endDate by remember { mutableStateOf(p["end_date"] as? String ?: "") }
    var location by remember { mutableStateOf(p["location"] as? String ?: "") }
    var address by remember { mutableStateOf(p["address"] as? String ?: "") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun publish() {
        val payload = draft.payload.orEmpty().toMutableMap()
        payload["description"] = description.trim()
        payload["position"] = position.trim()
        payload["website"] = website.trim()
        payload["order"] = order.trim()
        payload["short_description"] = shortDescription.trim()
        payload["start_date"] = startDate.trim()
        payload["end_date"] = endDate.trim()
        payload["location"] = location.trim()
        payload["address"] = address.trim()
        scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    ApiClient.api.updateContentDraft(
                        draft.id,
                        ContentDraftUpdateRequest(title = title.trim(), payload = payload),
                    )
                    ApiClient.api.approveContentDraft(draft.id)
                }
                onChanged()
            } catch (e: Exception) {
                onError(e.message ?: "Ошибка публикации")
            } finally {
                busy = false
            }
        }
    }

    fun reject() {
        scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) { ApiClient.api.rejectContentDraft(draft.id) }
                onChanged()
            } catch (e: Exception) {
                onError(e.message ?: "Ошибка")
            } finally {
                busy = false
            }
        }
    }

    Card(Modifier.fillMaxWidth().padding(vertical = 6.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
        Column(Modifier.padding(12.dp)) {
            Text(contentTypeLabel(draft), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("Заголовок") })

            if (draft.contentType == "team") {
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(position, { position = it }, Modifier.fillMaxWidth(), label = { Text("Должность") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(website, { website = it }, Modifier.fillMaxWidth(), label = { Text("Ссылка на сайт") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(order, { order = it }, Modifier.fillMaxWidth(), label = { Text("Порядок отображения") }, singleLine = true)
            } else if (draft.contentType == "event") {
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(shortDescription, { shortDescription = it }, Modifier.fillMaxWidth(), label = { Text("Краткое описание") }, minLines = 2)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(startDate, { startDate = it }, Modifier.fillMaxWidth(), label = { Text("Начало") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(endDate, { endDate = it }, Modifier.fillMaxWidth(), label = { Text("Окончание") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(location, { location = it }, Modifier.fillMaxWidth(), label = { Text("Место") }, singleLine = true)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(address, { address = it }, Modifier.fillMaxWidth(), label = { Text("Адрес") }, singleLine = true)
            }

            Spacer(Modifier.height(6.dp))
            OutlinedTextField(description, { description = it }, Modifier.fillMaxWidth(), label = { Text("Описание") }, minLines = 3)

            Spacer(Modifier.height(12.dp))
            Button(onClick = { publish() }, enabled = !busy && title.isNotBlank(), modifier = Modifier.fillMaxWidth()) {
                if (busy) CircularProgressIndicator(Modifier.height(18.dp)) else Text("Опубликовать")
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { reject() }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Отклонить", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}
