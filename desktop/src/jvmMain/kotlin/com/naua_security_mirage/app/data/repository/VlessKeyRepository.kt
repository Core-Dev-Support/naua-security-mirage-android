package com.naua_security_mirage.app.data.repository

import com.google.gson.JsonObject
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.supabase.MirageSupabaseDns
import com.naua_security_mirage.app.data.supabase.SupabaseConfig
import com.naua_security_mirage.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.Inet4Address
import java.net.InetAddress
import java.util.Properties
import java.util.concurrent.TimeUnit

/**
 * Desktop free-node repository powered by the shared [FreeNodeHelper] so
 * Desktop and Android receive the exact same NL-prioritized free server list
 * and country labels from Supabase `functions/v1/free-servers`.
 */
class VlessKeyRepository(
    private val deviceIdRepository: DeviceIdRepository
) {
    private val dataDir: File = File(
        System.getenv("APPDATA") ?: System.getProperty("user.home"),
        "NAUA Security Mirage"
    ).apply { mkdirs() }

    private val httpClient = OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val system = try { Dns.SYSTEM.lookup(hostname) } catch (_: Throwable) { emptyList() }
                if (system.isNotEmpty()) {
                    return system.sortedBy { if (it is Inet4Address) 0 else 1 }
                }
                return MirageSupabaseDns.resolveHostDoh(hostname)
            }
        })
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(4, TimeUnit.SECONDS)
        .build()

    private val apiUrl: String by lazy {
        System.getenv("MIRAGE_API_URL")?.trim()?.takeIf { it.isNotEmpty() }
            ?: packagedApiUrl()
    }

    private fun packagedApiUrl(): String = try {
        javaClass.classLoader?.getResourceAsStream("mirage.properties")?.use { stream ->
            Properties().apply { load(stream) }.getProperty("apiUrl").orEmpty().trim()
        }.orEmpty()
    } catch (_: Exception) {
        ""
    }

    suspend fun getVlessServers(forceRefresh: Boolean = false): List<VlessServer> = withContext(Dispatchers.IO) {
        val servers = mutableListOf<VlessServer>()

        if (!forceRefresh && isCacheFresh()) {
            parseCachedConfig(servers)
            if (servers.isNotEmpty()) {
                return@withContext servers.take(FreeNodeHelper.MAX_FREE_SERVERS)
            }
        }

        val deviceId = deviceIdRepository.getOrCreateDeviceId()

        // 1. Primary: shared Supabase `free-servers` edge function (NL prioritized)
        val edgeBody = FreeNodeHelper.fetchFromEdge(
            supabaseUrl = SupabaseConfig.SUPABASE_URL,
            supabaseAnonKey = SupabaseConfig.getAnonKey(),
            deviceId = deviceId
        )
        if (!edgeBody.isNullOrBlank()) {
            val count = runCatching { FreeNodeHelper.parseResponseBody(edgeBody, servers) }.getOrDefault(0)
            if (count > 0) {
                cacheLiveConfig(edgeBody)
                AppLogger.i(TAG, "Free server-fn: получено узлов: $count")
            }
        }

        // 2. Fallback: direct upstream API if configured in mirage.properties / env
        if (servers.isEmpty() && apiUrl.isNotBlank()) {
            kotlinx.coroutines.withTimeoutOrNull(4500) {
                try {
                    val payload = JsonObject().apply { addProperty("deviceId", deviceId) }
                    val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
                    val request = Request.Builder()
                        .url(apiUrl)
                        .post(body)
                        .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/120.0.0.0 Safari/537.36")
                        .header("Content-Type", "application/json")
                        .build()
                    httpClient.newCall(request).execute().use { response ->
                        if (response.isSuccessful) {
                            val respBody = response.body?.string()
                            if (!respBody.isNullOrEmpty()) {
                                val count = FreeNodeHelper.parseResponseBody(respBody, servers)
                                if (count > 0) cacheLiveConfig(respBody)
                            }
                        } else {
                            AppLogger.w(TAG, "API бесплатных узлов вернул код ${response.code}")
                        }
                    }
                } catch (e: Exception) {
                    AppLogger.e(TAG, "Не удалось получить бесплатные узлы: ${e.message}")
                }
                Unit
            }
        }

        if (servers.isEmpty()) {
            parseCachedConfig(servers)
        }

        servers.take(FreeNodeHelper.MAX_FREE_SERVERS)
    }

    private fun cacheFile(): File = File(dataDir, CACHE_FILE_NAME)

    private fun isCacheFresh(): Boolean {
        val f = cacheFile()
        return f.exists() && System.currentTimeMillis() - f.lastModified() < CACHE_AGE_MS
    }

    private fun cacheLiveConfig(body: String) {
        try {
            if (body.length <= MAX_CACHE_CHARS) {
                cacheFile().writeText(body)
            }
        } catch (_: Exception) {}
    }

    private fun parseCachedConfig(servers: MutableList<VlessServer>) {
        try {
            val f = cacheFile()
            if (!f.exists() || System.currentTimeMillis() - f.lastModified() > CACHE_STALE_MS) return
            FreeNodeHelper.parseResponseBody(f.readText(), servers)
        } catch (_: Exception) {}
    }

    companion object {
        private const val TAG = "VlessKeyRepository"
        private const val CACHE_FILE_NAME = "free_panel_cache.json"
        private const val MAX_CACHE_CHARS = 256 * 1024
        private const val CACHE_AGE_MS = 10 * 60 * 1000L
        private const val CACHE_STALE_MS = 24 * 60 * 60 * 1000L
    }
}
