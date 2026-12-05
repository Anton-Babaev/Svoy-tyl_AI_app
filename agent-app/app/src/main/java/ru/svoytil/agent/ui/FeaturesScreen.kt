package ru.svoytil.agent.ui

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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.FeatureRequestDto
import ru.svoytil.agent.data.FeatureRequestIn

private val CategoryLabels = listOf(
    "bug" to "Баг",
    "feature" to "Фича",
    "improvement" to "Улучшение",
)
private val PriorityLabels = listOf(
    "high" to "Важно",
    "medium" to "Средне",
    "low" to "Не срочно",
)

/** Раздел «Фичи»: форма-опросник для запросов на доработку/исправление. */
@Composable
fun FeaturesScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<FeatureRequestDto>>(emptyList()) }
    var category by remember { mutableStateOf("feature") }
    var priority by remember { mutableStateOf("medium") }
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }

    fun reload() {
        scope.launch {
            try {
                items = withContext(Dispatchers.IO) { ApiClient.api.listFeatures() }
                error = null
            } catch (e: Exception) {
                error = e.message
            } finally {
                loaded = true
            }
        }
    }

    fun submit() {
        if (title.isBlank() || busy) return
        scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    ApiClient.api.createFeature(
                        FeatureRequestIn(category, title.trim(), description.trim(), priority),
                    )
                }
                title = ""
                description = ""
                reload()
            } catch (e: Exception) {
                error = e.message
            } finally {
                busy = false
            }
        }
    }

    fun delete(id: Long) {
        scope.launch {
            try {
                withContext(Dispatchers.IO) { ApiClient.api.deleteFeature(id) }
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
                "Фичи",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Spacer(Modifier.height(8.dp))

        Text("Что нужно сделать?", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        Row(Modifier.fillMaxWidth()) {
            CategoryLabels.forEach { (value, label) ->
                FilterChip(
                    selected = category == value,
                    onClick = { category = value },
                    label = { Text(label) },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Короткое название") },
        )

        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth()) {
            PriorityLabels.forEach { (value, label) ->
                FilterChip(
                    selected = priority == value,
                    onClick = { priority = value },
                    label = { Text(label) },
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
        }

        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = description,
            onValueChange = { description = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Подробное описание") },
            minLines = 3,
        )

        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { submit() },
            enabled = !busy && title.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.height(18.dp)) else Text("Добавить")
        }

        if (error != null) {
            Spacer(Modifier.height(8.dp))
            Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Spacer(Modifier.height(16.dp))
        Text("Мои запросы", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(4.dp))
        if (!loaded) {
            CircularProgressIndicator()
        } else if (items.isEmpty()) {
            Text("Пока пусто", color = MaterialTheme.colorScheme.outline)
        } else {
            items.forEach { f ->
                Card(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val catLabel = CategoryLabels.firstOrNull { it.first == f.category }?.second ?: f.category
                            val priLabel = PriorityLabels.firstOrNull { it.first == f.priority }?.second ?: f.priority
                            Text(
                                "[$catLabel · $priLabel]",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.outline,
                            )
                            Spacer(Modifier.weight(1f))
                            TextButton(onClick = { delete(f.id) }) { Text("🗑") }
                        }
                        Text(f.title ?: "", style = MaterialTheme.typography.titleSmall)
                        if (!f.description.isNullOrBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(f.description, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(72.dp))
    }
}
