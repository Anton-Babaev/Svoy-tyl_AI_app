package ru.svoytil.agent.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.R
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.ContentDraftDto
import ru.svoytil.agent.data.NewsDto
import ru.svoytil.agent.data.TokenStore

/** Главная страница-дашборд + проваливание в разделы. */
@Composable
fun HomeScreen(tokenStore: TokenStore, openEventId: Long = -1L) {
    var registered by remember { mutableStateOf(tokenStore.isRegistered) }
    var manualType by remember { mutableStateOf<String?>(null) }
    var section by remember { mutableStateOf<String?>(null) }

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
        "calendar" -> CalendarScreen(openEventId = openEventId, onBack = { section = null })
        "contacts" -> ContactsScreen(onBack = { section = null })
        else -> Dashboard(onOpenSection = { section = it }, onManualCreate = { manualType = it })
    }
}

@Composable
private fun Dashboard(onOpenSection: (String) -> Unit, onManualCreate: (String) -> Unit) {
    var pendingCount by remember { mutableStateOf(0) }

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
        // Логотип ассоциации — сверху по центру
        Image(
            painter = painterResource(R.drawable.logo),
            contentDescription = "Логотип",
            modifier = Modifier
                .size(96.dp)
                .align(Alignment.CenterHorizontally)
                .padding(top = 8.dp),
        )

        // Поиск — сверху
        SearchScreen()

        SectionDivider()

        // На согласовании (кнопка со счётчиком)
        Column(Modifier.padding(horizontal = 16.dp)) {
            Button(onClick = { onOpenSection("approval") }, modifier = Modifier.fillMaxWidth()) {
                Text(if (pendingCount > 0) "На согласовании ($pendingCount)" else "На согласовании")
            }
        }

        SectionDivider()

        // Добавить на сайт
        Text(
            "Добавить на сайт",
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp),
        )
        Column(Modifier.padding(horizontal = 16.dp)) {
            AddSiteButton("Новость") { onManualCreate("news") }
            AddSiteButton("Мероприятие") { onManualCreate("event") }
            AddSiteButton("Мера поддержки") { onManualCreate("measure") }
            AddSiteButton("Сотрудник") { onManualCreate("employee") }
            AddSiteButton("Ключевой партнёр") { onManualCreate("partner") }
        }

        SectionDivider()

        // Календарь (кнопка)
        Column(Modifier.padding(horizontal = 16.dp)) {
            Button(onClick = { onOpenSection("calendar") }, modifier = Modifier.fillMaxWidth()) {
                Text("Календарь")
            }
        }

        SectionDivider()

        // Контакты (кнопка)
        Column(Modifier.padding(horizontal = 16.dp)) {
            Button(onClick = { onOpenSection("contacts") }, modifier = Modifier.fillMaxWidth()) {
                Text("Контакты")
            }
        }

        Spacer(Modifier.height(24.dp))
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
            Text(
                "На согласовании",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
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
        }
    }

    if (selectedNews != null) {
        Dialog(
            onDismissRequest = { selectedNews = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                TextButton(onClick = { selectedNews = null }) { Text("← Назад") }
                NewsCard(
                    selectedNews!!,
                    onChanged = { reload(); selectedNews = null },
                    onError = { error = it },
                )
            }
        }
    }

    if (selectedDraft != null) {
        Dialog(
            onDismissRequest = { selectedDraft = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                TextButton(onClick = { selectedDraft = null }) { Text("← Назад") }
                ContentDraftCard(
                    selectedDraft!!,
                    onChanged = { reload(); selectedDraft = null },
                    onError = { error = it },
                )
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
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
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
    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text("${contentTypeLabel(draft)}: ${draft.title}", style = MaterialTheme.typography.titleSmall)
            val s = draftSummary(draft.payload)
            if (s.isNotBlank()) {
                Text(s, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}
