package com.naua_security_mirage.app.data.repository

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.google.gson.JsonObject
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.supabase.SupabaseConfig
import com.naua_security_mirage.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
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
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class VlessKeyRepository(
    private val context: Context,
    private val deviceIdRepository: DeviceIdRepository
) {

    private val httpClient = OkHttpClient.Builder()
        .dns(object : Dns {
            override fun lookup(hostname: String): List<InetAddress> {
                val system = try {
                    Dns.SYSTEM.lookup(hostname)
                } catch (_: Throwable) {
                    emptyList()
                }
                if (system.isNotEmpty()) {
                    return system.sortedBy { if (it is Inet4Address) 0 else 1 }
                }
                return SupabaseConfig.resolveHostDoh(hostname)
                    .sortedBy { if (it is Inet4Address) 0 else 1 }
            }
        })
        .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
        .connectTimeout(2500, TimeUnit.MILLISECONDS)
        .readTimeout(3500, TimeUnit.MILLISECONDS)
        .build()

    @Volatile
    var lastFetchPanelReachable: Boolean = false
        private set

    private fun getCertDigest(): ByteArray {
        return try {
            val pm = context.packageManager
            val packageName = context.packageName
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
                val signingInfo = packageInfo.signingInfo ?: return ByteArray(32)
                if (signingInfo.hasMultipleSigners()) {
                    signingInfo.apkContentsSigners
                } else {
                    signingInfo.signingCertificateHistory
                }
            } else {
                @Suppress("DEPRECATION")
                val packageInfo = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
                @Suppress("DEPRECATION")
                packageInfo.signatures
            }
            if (signatures.isNullOrEmpty()) return ByteArray(32)
            MessageDigest.getInstance("SHA-256").digest(signatures[0].toByteArray())
        } catch (_: Throwable) {
            ByteArray(32)
        }
    }

    private fun deriveKey(): ByteArray {
        val cert = getCertDigest()
        val derived = ByteArray(32)
        for (i in 0 until 32) {
            derived[i] = (BASE_SEED[i].toInt() xor cert[i].toInt()).toByte()
        }
        return derived
    }

    private fun mask(data: ByteArray): String {
        val key = deriveKey()
        val res = ByteArray(data.size)
        for (i in data.indices) {
            res[i] = (data[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
        return String(res, Charsets.UTF_8)
    }

    private val apiUrl: String by lazy { decoded(ENC_API_URL) }

    private fun decoded(blob: ByteArray): String = mask(blob).also {
        AppLogger.registerSecrets(it)
    }

    private fun registerServerSecrets(server: VlessServer) {
        AppLogger.registerSecrets(server.serverName, server.host, server.address, server.path)
        AppLogger.i(
            TAG,
            "Free node ${server.tag}: network=${server.network}, security=${server.security}, " +
                "port=${server.port}, flow=${if (server.flow.isBlank()) "flowless" else "vision"}, " +
                "mode=${server.mode}, path_present=${server.path.isNotBlank()}, " +
                "path_query=${server.path.contains('?')}"
        )
    }

    suspend fun getVlessServers(forceRefresh: Boolean = false): List<VlessServer> = withContext(Dispatchers.IO) {
        val servers = mutableListOf<VlessServer>()
        lastFetchPanelReachable = false

        val freshFromCache = mutableListOf<VlessServer>()
        if (!forceRefresh && isCacheFresh()) {
            parseCachedLiveConfig(freshFromCache)
        }
        if (freshFromCache.isNotEmpty()) {
            AppLogger.i(
                TAG,
                "Список бесплатных узлов из кэша, возраст ${cacheAgeMinutes()} мин, панель не опрашивается"
            )
            return@withContext freshFromCache.take(FreeNodeHelper.MAX_FREE_SERVERS)
        }

        val deviceId = deviceIdRepository.getOrCreateDeviceId()

        // 1. Primary: shared Supabase `free-servers` edge function (NL prioritized)
        val edgeBody = FreeNodeHelper.fetchFromEdge(
            supabaseUrl = SupabaseConfig.SUPABASE_URL,
            supabaseAnonKey = SupabaseConfig.SUPABASE_ANON_KEY,
            deviceId = deviceId
        )
        if (!edgeBody.isNullOrBlank()) {
            val parsed = runCatching {
                FreeNodeHelper.parseResponseBody(edgeBody, servers, ::registerServerSecrets)
            }.getOrDefault(0)
            if (parsed > 0) {
                lastFetchPanelReachable = true
                cacheLiveConfig(edgeBody)
                AppLogger.i(TAG, "Free server-fn: разобрано узлов: $parsed")
            }
        }

        // 2. Fallback: direct upstream API if edge function is unreachable
        var definitiveEmpty = false
        repeat(if (servers.isEmpty()) 2 else 0) { attempt ->
            if (servers.isNotEmpty() || definitiveEmpty) return@repeat
            kotlinx.coroutines.withTimeoutOrNull(4500L) {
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
                                lastFetchPanelReachable = true
                                val parsed = FreeNodeHelper.parseResponseBody(respBody, servers, ::registerServerSecrets)
                                AppLogger.i(TAG, "Free API: разобрано узлов: $parsed")
                                if (servers.isNotEmpty()) {
                                    cacheLiveConfig(respBody)
                                } else {
                                    definitiveEmpty = true
                                }
                            } else {
                                AppLogger.w(TAG, "Free API: пустое тело ответа")
                                definitiveEmpty = true
                            }
                        } else {
                            AppLogger.w(TAG, "Free API: код ${response.code}")
                        }
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to fetch servers from API: ${e.message}")
                }
                Unit
            }
            if (servers.isEmpty() && !definitiveEmpty && attempt == 0) {
                Log.w(TAG, "Повторный запрос списка узлов после паузы")
                delay(300)
            }
        }

        AppLogger.i(TAG, "Free API parsed nodes=${servers.size}")

        if (servers.isEmpty()) {
            parseCachedLiveConfig(servers)
        }
        if (servers.isEmpty()) {
            AppLogger.w(TAG, "Панель не вернула ни одного узла, встроенных запасных узлов больше нет")
        }

        servers.take(FreeNodeHelper.MAX_FREE_SERVERS)
    }

    private fun cacheLiveConfig(responseBody: String) {
        try {
            if (responseBody.length > MAX_CACHE_CHARS) return
            cacheFile().writeText(responseBody)
        } catch (_: Throwable) {
        }
    }

    private fun parseCachedLiveConfig(servers: MutableList<VlessServer>) {
        try {
            val file = cacheFile()
            if (!file.exists()) return
            if (System.currentTimeMillis() - file.lastModified() > CACHE_STALE_MS) {
                AppLogger.w(TAG, "Кэш панели старше суток, узлов не будет")
                return
            }
            FreeNodeHelper.parseResponseBody(file.readText(), servers, ::registerServerSecrets)
            if (servers.isNotEmpty()) {
                AppLogger.i(TAG, "Панель недоступна: используется кэш последней рабочей конфигурации")
            }
        } catch (e: Throwable) {
            AppLogger.w(TAG, "Кэш панели не читается: ${e.message}")
        }
    }

    private fun cacheFile(): File = File(context.filesDir, CACHE_FILE_NAME)

    private fun isCacheFresh(now: Long = System.currentTimeMillis()): Boolean {
        val file = cacheFile()
        return file.exists() && now - file.lastModified() < CACHE_AGE_MS
    }

    private fun cacheAgeMinutes(now: Long = System.currentTimeMillis()): Long {
        val file = cacheFile()
        if (!file.exists()) return -1L
        return (now - file.lastModified()) / 60_000L
    }

    companion object {
        private const val TAG = "VlessKeyRepository"
        private const val CACHE_FILE_NAME = "free_panel_cache.json"
        private const val MAX_CACHE_CHARS = 256 * 1024
        private const val CACHE_AGE_MS = 10 * 60 * 1000L
        private const val CACHE_STALE_MS = 24 * 60 * 60 * 1000L

        private val BASE_SEED = byteArrayOf(
            0x3E.toByte(), 0x71.toByte(), 0x95.toByte(), 0x2A.toByte(), 0x5D.toByte(), 0x8B.toByte(), 0x47.toByte(), 0x1C.toByte(),
            0xF0.toByte(), 0x6E.toByte(), 0xD3.toByte(), 0xA5.toByte(), 0x18.toByte(), 0x7F.toByte(), 0x24.toByte(), 0x9B.toByte(),
            0xC2.toByte(), 0x56.toByte(), 0x8D.toByte(), 0x31.toByte(), 0x4A.toByte(), 0x7E.toByte(), 0x0F.toByte(), 0x93.toByte(),
            0x68.toByte(), 0x2C.toByte(), 0xB4.toByte(), 0x51.toByte(), 0xE7.toByte(), 0x39.toByte(), 0x10.toByte(), 0x8F.toByte()
        )

        private val ENC_API_URL = byteArrayOf(
            0xF6.toByte(), 0x86.toByte(), 0xD1.toByte(), 0x2B.toByte(), 0xC6.toByte(), 0xE1.toByte(), 0xC1.toByte(), 0x8F.toByte(),
            0x2C.toByte(), 0x1A.toByte(), 0xE0.toByte(), 0x9F.toByte(), 0xBB.toByte(), 0x4B.toByte(), 0xB6.toByte(), 0x5E.toByte(),
            0x82.toByte(), 0xD6.toByte(), 0x58.toByte(), 0xBC.toByte(), 0xD5.toByte(), 0x23.toByte(), 0x59.toByte(), 0x42.toByte(),
            0x65.toByte(), 0x8A.toByte(), 0x00.toByte(), 0xB5.toByte(), 0xA8.toByte(), 0x4F.toByte(), 0xD7.toByte(), 0x6F.toByte(),
            0xF9.toByte(), 0x9B.toByte(), 0xD6.toByte(), 0x2F.toByte(), 0xD0.toByte(), 0xA9.toByte()
        )
    }
}
