package ru.svoytil.agent.data

import okhttp3.Dns
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import ru.svoytil.agent.BuildConfig
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Синглтон Retrofit-клиента. Base URL задаётся в BuildConfig.API_BASE_URL
 * (см. app/build.gradle.kts) — для локальной отладки поменяйте на адрес сервера.
 */
object ApiClient {

    @Volatile
    private var tokenProvider: (() -> String?)? = null

    /** Инициализировать источник токена (вызывается при старте приложения). */
    fun init(provider: () -> String?) {
        tokenProvider = provider
    }

    /**
     * Прямой резолвер: домен агента сразу маппится на IP сервера (VPS),
     * чтобы приложение не зависело от DNS телефона. SSL при этом проверяется
     * по имени домена (сертификат выпущен для agent.svoy-til.ru).
     */
    private val directDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (hostname == "agent.svoy-til.ru") {
                return listOf(InetAddress.getByName("5.63.153.76"))
            }
            return Dns.SYSTEM.lookup(hostname)
        }
    }

    /** Общий HTTP-клиент (с прямым DNS-резолвером) — также используется Coil для картинок. */
    val okHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .dns(directDns)
            .addInterceptor { chain ->
                val token = tokenProvider?.invoke()
                val request = if (token.isNullOrBlank()) {
                    chain.request()
                } else {
                    chain.request().newBuilder()
                        .addHeader("Authorization", "Bearer $token")
                        .build()
                }
                chain.proceed(request)
            }
            .build()
    }

    val api: AgentApi by lazy {
        Retrofit.Builder()
            .baseUrl(BuildConfig.API_BASE_URL.ensureTrailingSlash())
            .client(okHttpClient)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(AgentApi::class.java)
    }
}

private fun String.ensureTrailingSlash(): String =
    if (endsWith("/")) this else "$this/"
