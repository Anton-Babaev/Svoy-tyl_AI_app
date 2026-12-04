package ru.svoytil.agent.ui

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.toRequestBody
import ru.svoytil.agent.BuildConfig
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.PersonCreateRequest
import ru.svoytil.agent.data.PersonDto
import ru.svoytil.agent.data.PersonUpdateRequest

private data class PhoneContact(val id: Long, val name: String, val phone: String?, val photoUri: String?)

private fun photoUrl(photoPath: String?): String? {
    if (photoPath.isNullOrBlank()) return null
    val name = photoPath.substringAfterLast('/')
    return BuildConfig.API_BASE_URL.trimEnd('/') + "/uploads/contacts/" + name
}

/** Читает контакты из записной книги (имя, телефон, фото). */
private fun readPhoneContacts(context: Context): List<PhoneContact> {
    val result = mutableListOf<PhoneContact>()
    val resolver = context.contentResolver
    resolver.query(
        ContactsContract.Contacts.CONTENT_URI,
        arrayOf(
            ContactsContract.Contacts._ID,
            ContactsContract.Contacts.DISPLAY_NAME,
            ContactsContract.Contacts.PHOTO_URI,
        ),
        null,
        null,
        ContactsContract.Contacts.DISPLAY_NAME + " ASC",
    )?.use { cursor ->
        val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
        val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME)
        val photoIdx = cursor.getColumnIndex(ContactsContract.Contacts.PHOTO_URI)
        while (cursor.moveToNext()) {
            val id = cursor.getLong(idIdx)
            val name = cursor.getString(nameIdx) ?: continue
            val photoUri = cursor.getString(photoIdx)
            var phone: String? = null
            resolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID + " = ?",
                arrayOf(id.toString()),
                null,
            )?.use { p ->
                if (p.moveToFirst()) phone = p.getString(0)
            }
            result.add(PhoneContact(id, name, phone, photoUri))
        }
    }
    return result
}

@Composable
fun ContactsScreen(onBack: (() -> Unit)? = null) {
    var people by remember { mutableStateOf<List<PersonDto>>(emptyList()) }
    var importing by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<PersonDto?>(null) }
    var refreshKey by remember { mutableStateOf(0) }

    LaunchedEffect(refreshKey) {
        people = try {
            withContext(Dispatchers.IO) { ApiClient.api.people() }
        } catch (e: Exception) {
            emptyList()
        }
    }

    when {
        importing -> ImportScreen(
            onBack = { importing = false },
            onDone = { importing = false; refreshKey++ },
        )
        editing != null -> PersonCard(
            person = editing!!,
            onBack = { editing = null },
            onSaved = { editing = null; refreshKey++ },
        )
        else -> {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
                if (onBack != null) {
                    Box(Modifier.fillMaxWidth().padding(16.dp)) {
                        TextButton(onClick = { onBack() }) { Text("← Назад", color = Color.White) }
                        Text(
                            "Контакты",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White,
                            modifier = Modifier.align(Alignment.Center),
                        )
                    }
                }
                PeopleList(people, onImport = { importing = true }, onOpen = { editing = it })
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Список контактов
// ---------------------------------------------------------------------------
@Composable
private fun PeopleList(
    people: List<PersonDto>,
    onImport: () -> Unit,
    onOpen: (PersonDto) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) {
            Text("📥 Импорт из записной книги")
        }
        Spacer(Modifier.height(12.dp))

        if (people.isEmpty()) {
            Text(
                "Пока нет сохранённых контактов",
                color = MaterialTheme.colorScheme.outline,
            )
        } else {
            Column {
                people.forEach { p ->
                    Card(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable { onOpen(p) },
                    ) {
                        Row(
                            Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val url = photoUrl(p.photoPath)
                            if (url != null) {
                                AsyncImage(
                                    model = url,
                                    contentDescription = null,
                                    modifier = Modifier.size(44.dp).clip(CircleShape),
                                )
                            } else {
                                Box(
                                    Modifier.size(44.dp).clip(CircleShape),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text("👤", style = MaterialTheme.typography.titleLarge)
                                }
                            }
                            Spacer(Modifier.size(12.dp))
                            Column {
                                Text(p.name, style = MaterialTheme.typography.titleSmall)
                                p.phone?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                                p.position?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Импорт из записной книги (с галочками)
// ---------------------------------------------------------------------------
@Composable
private fun ImportScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val context = LocalContext.current
    var contacts by remember { mutableStateOf<List<PhoneContact>>(emptyList()) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        contacts = withContext(Dispatchers.IO) { readPhoneContacts(context) }
    }

    fun save() {
        val chosen = contacts.filter { it.id in selected }
        if (chosen.isEmpty()) return
        scope.launch {
            busy = true
            message = null
            try {
                withContext(Dispatchers.IO) {
                    for (c in chosen) {
                        val p = ApiClient.api.createPerson(
                            PersonCreateRequest(name = c.name, phone = c.phone)
                        )
                        if (c.photoUri != null) {
                            try {
                                val uri = Uri.parse(c.photoUri)
                                val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                                if (bytes != null && bytes.isNotEmpty()) {
                                    val part = MultipartBody.Part.createFormData(
                                        "file", "photo.jpg",
                                        bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()),
                                    )
                                    ApiClient.api.uploadPersonPhoto(p.id, part)
                                }
                            } catch (e: Exception) {
                                // фото не критично — пропускаем
                            }
                        }
                    }
                }
                onDone()
            } catch (e: Exception) {
                message = "Ошибка: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp)) {
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Назад") }
        }
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Поиск по контактам") },
            singleLine = true,
        )
        Spacer(Modifier.height(8.dp))

        val filtered = contacts.filter {
            query.isBlank() || it.name.contains(query, ignoreCase = true) || (it.phone?.contains(query) == true)
        }

        Column {
            filtered.forEach { c ->
                Row(
                    Modifier.fillMaxWidth().clickable {
                        selected = if (c.id in selected) selected - c.id else selected + c.id
                    }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = c.id in selected,
                        onCheckedChange = {
                            selected = if (c.id in selected) selected - c.id else selected + c.id
                        },
                    )
                    Column {
                        Text(c.name, style = MaterialTheme.typography.titleSmall)
                        c.phone?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    }
                }
            }
        }

        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        Spacer(Modifier.height(8.dp))
        Button(
            onClick = { save() },
            enabled = !busy && selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp))
            else Text("Сохранить выбранные (${selected.size})")
        }
    }
}

// ---------------------------------------------------------------------------
// Карточка контакта (просмотр/редактирование)
// ---------------------------------------------------------------------------
@Composable
private fun PersonCard(person: PersonDto, onBack: () -> Unit, onSaved: () -> Unit) {
    var editing by remember { mutableStateOf(false) }
    if (editing) {
        PersonEditForm(person, onBack = { editing = false }, onSaved = onSaved)
    } else {
        PersonView(person, onBack = onBack, onEdit = { editing = true }, onSaved = onSaved)
    }
}

@Composable
private fun PersonView(person: PersonDto, onBack: () -> Unit, onEdit: () -> Unit, onSaved: () -> Unit) {
    var busy by remember { mutableStateOf(false) }
    var showDelete by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun delete() {
        scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    val resp = ApiClient.api.deletePerson(person.id)
                    if (!resp.isSuccessful) throw RuntimeException("Ошибка удаления (${resp.code()})")
                }
                onSaved()
            } catch (e: Exception) {
                message = "Ошибка: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Назад") }
        }
        Spacer(Modifier.height(8.dp))

        val url = photoUrl(person.photoPath)
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.size(160.dp).clip(CircleShape).align(Alignment.CenterHorizontally),
            )
            Spacer(Modifier.height(12.dp))
        }

        Text(person.name, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        person.phone?.let { Text("📞 $it", style = MaterialTheme.typography.bodyMedium) }
        person.position?.let { Text("💼 $it", style = MaterialTheme.typography.bodyMedium) }
        if (!person.interests.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("Увлечения:", style = MaterialTheme.typography.titleSmall)
            Text(person.interests, style = MaterialTheme.typography.bodyMedium)
        }
        if (!person.agreements.isNullOrBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("Договорённости:", style = MaterialTheme.typography.titleSmall)
            Text(person.agreements, style = MaterialTheme.typography.bodyMedium)
        }

        Spacer(Modifier.height(20.dp))
        Button(onClick = onEdit, modifier = Modifier.fillMaxWidth()) { Text("Редактировать") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = { showDelete = true }, modifier = Modifier.fillMaxWidth()) {
            Text("Удалить", color = MaterialTheme.colorScheme.error)
        }
        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
    }

    if (showDelete) {
        AlertDialog(
            onDismissRequest = { showDelete = false },
            title = { Text("Удалить контакт?") },
            text = { Text("Контакт будет удалён без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = { showDelete = false; delete() }) {
                    Text("Удалить", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDelete = false }) { Text("Отмена") }
            },
        )
    }
}

@Composable
private fun PersonEditForm(person: PersonDto, onBack: () -> Unit, onSaved: () -> Unit) {
    var name by remember { mutableStateOf(person.name) }
    var phone by remember { mutableStateOf(person.phone ?: "") }
    var position by remember { mutableStateOf(person.position ?: "") }
    var interests by remember { mutableStateOf(person.interests ?: "") }
    var agreements by remember { mutableStateOf(person.agreements ?: "") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                busy = true
                try {
                    val bytes = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    }
                    if (bytes != null && bytes.isNotEmpty()) {
                        val part = MultipartBody.Part.createFormData(
                            "file", "photo.jpg",
                            bytes.toRequestBody("image/jpeg".toMediaTypeOrNull()),
                        )
                        withContext(Dispatchers.IO) { ApiClient.api.uploadPersonPhoto(person.id, part) }
                    }
                } catch (e: Exception) {
                    message = "Ошибка фото: ${e.message}"
                } finally {
                    busy = false
                }
            }
        }
    }

    fun save() {
        scope.launch {
            busy = true
            message = null
            try {
                withContext(Dispatchers.IO) {
                    ApiClient.api.updatePerson(
                        person.id,
                        PersonUpdateRequest(
                            name = name.trim(),
                            phone = phone.trim().ifBlank { null },
                            position = position.trim().ifBlank { null },
                            interests = interests.trim().ifBlank { null },
                            agreements = agreements.trim().ifBlank { null },
                        ),
                    )
                }
                onSaved()
            } catch (e: Exception) {
                message = "Ошибка: ${e.message}"
            } finally {
                busy = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp)
    ) {
        Box(Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("← Назад") }
            Text(
                "Редактирование",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.align(Alignment.Center),
            )
        }
        Spacer(Modifier.height(8.dp))

        OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Имя") }, singleLine = true)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(phone, { phone = it }, Modifier.fillMaxWidth(), label = { Text("Телефон") }, singleLine = true)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(position, { position = it }, Modifier.fillMaxWidth(), label = { Text("Должность/роль") }, singleLine = true)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(interests, { interests = it }, Modifier.fillMaxWidth(), label = { Text("Увлечения") }, minLines = 2)
        Spacer(Modifier.height(6.dp))
        OutlinedTextField(agreements, { agreements = it }, Modifier.fillMaxWidth(), label = { Text("Договорённости") }, minLines = 2)
        Spacer(Modifier.height(6.dp))
        OutlinedButton(onClick = { photoPicker.launch("image/*") }, modifier = Modifier.fillMaxWidth()) {
            Text("📷 Добавить фото")
        }

        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { save() },
            enabled = !busy && name.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text("Сохранить")
        }

        message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = MaterialTheme.colorScheme.error)
        }
    }
}
