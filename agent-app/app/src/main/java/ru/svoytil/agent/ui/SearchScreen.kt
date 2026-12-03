package ru.svoytil.agent.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.SearchResultDto

private fun typeIcon(r: SearchResultDto): String = when {
    r.type == "person" -> "👤"
    r.type == "news" -> "📰"
    r.kind == "birthday" -> "🎂"
    r.type == "calendar" -> "☑️"
    else -> "📄"
}

/** Поиск по задачам, новостям и контенту. */
@Composable
fun SearchScreen() {
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<SearchResultDto>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun doSearch() {
        val q = query.trim()
        if (q.length < 2) return
        scope.launch {
            busy = true
            searched = true
            try {
                results = withContext(Dispatchers.IO) { ApiClient.api.search(q) }
            } catch (e: Exception) {
                results = emptyList()
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Text("Поиск", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Что найти?") },
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { doSearch() },
            enabled = !busy && query.trim().length >= 2,
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.height(20.dp)) else Text("Найти")
        }
        Spacer(Modifier.height(12.dp))

        when {
            busy -> CircularProgressIndicator()
            searched && results.isEmpty() -> Text(
                "Ничего не найдено",
                color = MaterialTheme.colorScheme.outline,
            )
            else -> LazyColumn {
                items(results) { r ->
                    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Column(Modifier.padding(12.dp)) {
                            Text(
                                "${typeIcon(r)} ${r.title}",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            r.subtitle?.let {
                                Text(
                                    it,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
