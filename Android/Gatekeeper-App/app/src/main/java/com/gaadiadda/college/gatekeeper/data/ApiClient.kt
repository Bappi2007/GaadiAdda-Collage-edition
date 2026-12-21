package com.gaadiadda.college.gatekeeper.data

import com.gaadiadda.college.gatekeeper.BuildConfig
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.net.URI
import java.util.concurrent.TimeUnit

object ApiClient {
    private val httpClient: OkHttpClient by lazy {
        // Deliberately no HTTP body logging interceptor so UIDs, tokens and PII never enter logs.
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    @Volatile
    private var cachedUrl: String? = null

    @Volatile
    private var cachedApi: GatekeeperApi? = null

    fun normalizeAndValidateBaseUrl(raw: String, allowLoopbackHttp: Boolean = BuildConfig.DEBUG): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val uri = runCatching { URI(trimmed) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        val isLoopback = host == "localhost" || host == "127.0.0.1" || host == "10.0.2.2"
        if (scheme != "https" && !(allowLoopbackHttp && scheme == "http" && isLoopback)) {
            return null
        }
        return if (trimmed.endsWith("/")) trimmed else "$trimmed/"
    }

    fun apiFor(baseUrl: String = BuildConfig.API_BASE_URL): GatekeeperApi {
        val normalized = normalizeAndValidateBaseUrl(baseUrl)
            ?: throw IllegalArgumentException("Live API base URL must use HTTPS.")
        val current = cachedApi
        if (current != null && cachedUrl == normalized) return current
        synchronized(this) {
            val existing = cachedApi
            if (existing != null && cachedUrl == normalized) return existing
            val created = Retrofit.Builder()
                .baseUrl(normalized)
                .client(httpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(GatekeeperApi::class.java)
            cachedUrl = normalized
            cachedApi = created
            return created
        }
    }

    val api: GatekeeperApi
        get() = apiFor(BuildConfig.API_BASE_URL)
}
