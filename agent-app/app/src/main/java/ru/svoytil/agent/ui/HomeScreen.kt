package ru.svoytil.agent.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import ru.svoytil.agent.data.TokenStore

/** Одна страница: вертикальный список всех разделов. */
@Composable
fun HomeScreen(tokenStore: TokenStore, openEventId: Long = -1L) {
    var registered by remember { mutableStateOf(tokenStore.isRegistered) }
    var manualType by remember { mutableStateOf<String?>(null) }

    if (!registered) {
        RegistrationForm(tokenStore = tokenStore, onRegistered = { registered = true })
        return
    }

    if (manualType != null) {
        ManualCreateScreen(type = manualType!!, onBack = { manualType = null })
        return
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        SectionTitle("Добавить на сайт")
        AddToSiteButtons(onSelect = { manualType = it })
        SectionDivider()

        SectionTitle("Согласование")
        NewsScreen()
        ContentApprovalScreen()
        SectionDivider()

        SectionTitle("Календарь")
        CalendarScreen(openEventId = openEventId)
        SectionDivider()

        SectionTitle("Контакты")
        ContactsScreen()
        SectionDivider()

        SectionTitle("Поиск")
        SearchScreen()

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    )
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

@Composable
private fun AddToSiteButtons(onSelect: (String) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp)) {
        Button(onClick = { onSelect("news") }, Modifier.fillMaxWidth()) { Text("Новость") }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { onSelect("event") }, Modifier.fillMaxWidth()) { Text("Мероприятие") }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { onSelect("measure") }, Modifier.fillMaxWidth()) { Text("Мера поддержки") }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { onSelect("employee") }, Modifier.fillMaxWidth()) { Text("Сотрудник") }
        Spacer(Modifier.height(6.dp))
        Button(onClick = { onSelect("partner") }, Modifier.fillMaxWidth()) { Text("Ключевой партнёр") }
    }
}
