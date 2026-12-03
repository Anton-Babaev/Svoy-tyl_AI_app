package ru.svoytil.agent.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.ContactBackupRequest
import ru.svoytil.agent.data.ContactsRepository

/** Периодический бэкап контактов: читает телефонную книгу и шлёт на сервер. */
class ContactsBackupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val contacts = ContactsRepository.readContacts(applicationContext)
        return try {
            ApiClient.api.backupContacts(ContactBackupRequest(contacts))
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }
}
