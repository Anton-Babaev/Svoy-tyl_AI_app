package ru.svoytil.agent

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.ImageLoader
import coil.ImageLoaderFactory
import ru.svoytil.agent.data.ApiClient
import ru.svoytil.agent.data.TokenStore
import ru.svoytil.agent.worker.ContactsBackupWorker
import ru.svoytil.agent.worker.ReminderWorker
import java.util.concurrent.TimeUnit

/** Точка входа приложения: держит TokenStore и инициализирует ApiClient. */
class App : Application(), ImageLoaderFactory {

    lateinit var tokenStore: TokenStore
        private set

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(ApiClient.okHttpClient)
            .crossfade(true)
            .build()

    override fun onCreate() {
        super.onCreate()
        tokenStore = TokenStore(this)
        ApiClient.init { tokenStore.token }
        createNotificationChannel()
        scheduleWorkers()
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Напоминания",
            NotificationManager.IMPORTANCE_DEFAULT,
        )
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun scheduleWorkers() {
        val contacts = PeriodicWorkRequestBuilder<ContactsBackupWorker>(24, TimeUnit.HOURS).build()
        val reminders = PeriodicWorkRequestBuilder<ReminderWorker>(15, TimeUnit.MINUTES).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "contacts_backup", ExistingPeriodicWorkPolicy.KEEP, contacts,
        )
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "reminders", ExistingPeriodicWorkPolicy.KEEP, reminders,
        )
    }

    companion object {
        const val CHANNEL_REMINDERS = "reminders"
    }
}
