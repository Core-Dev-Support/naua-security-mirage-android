package com.naua_security_mirage.app.data.repository

import android.content.Context
import android.util.Log
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.supabase.forSupabase
import com.naua_security_mirage.app.util.AppLogger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

class VlessKeyRepository(
    private val context: Context,
    private val deviceIdRepository: DeviceIdRepository
) {

    private val supabaseHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .forSupabase()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(6000, TimeUnit.MILLISECONDS)
            .build()
    }

    @Volatile
    var lastFetchPanelReachable: Boolean = false
        private set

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
            return@withContext freshFromCache.take(MAX_FREE_SERVERS)
        }

        val deviceId = deviceIdRepository.getOrCreateDeviceId()

        // Бесплатные узлы запрашиваются только через серверную функцию Supabase (`free-servers`),
        // чтобы адрес внешнего провайдера не хранился в клиенте и в публичном репозитории.
        repeat(2) { attempt ->
            if (servers.isNotEmpty()) return@repeat
            fetchFromServerFunction(deviceId, servers)
            if (servers.isEmpty() && attempt == 0) {
                Log.w(TAG, "Повторный запрос списка бесплатных узлов после паузы")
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

        val result = servers.take(MAX_FREE_SERVERS)
        result.forEach { server ->
            AppLogger.i(
                TAG,
                "Free candidate ${server.tag}: ${server.address}:${server.port}, " +
                    "network=${server.network}, security=${server.security}, " +
                    "mode=${server.mode}, path_present=${server.path.isNotBlank()}, " +
                    "path_query=${server.path.contains('?')}"
            )
        }
        result
    }

    private fun parseOutbounds(
        root: JsonObject,
        servers: MutableList<VlessServer>,
        sharedUserId: String? = null
    ) {
        val outbounds = root.getAsJsonArray("outbounds") ?: return
        for (elem in outbounds) {
            try {
                val obj = elem.asJsonObject
            val tag = obj.get("tag")?.asString ?: continue
            val protocol = obj.get("protocol")?.asString ?: continue

            if (protocol != "vless") continue

            val settings = obj.getAsJsonObject("settings") ?: continue
            val vnextArray = settings.getAsJsonArray("vnext") ?: continue
            if (vnextArray.size() == 0) continue

            val vnext = vnextArray[0].asJsonObject
            val address = vnext.get("address")?.asString ?: continue
            val port = vnext.get("port")?.asInt ?: 443
            val users = vnext.getAsJsonArray("users")
            val user = if (users != null && users.size() > 0) {
                users[0].asJsonObject
            } else if (!sharedUserId.isNullOrBlank()) {
                JsonObject().apply {
                    addProperty("id", sharedUserId)
                    addProperty("encryption", "none")
                }
            } else {
                continue
            }
            val uuid = user.get("id")?.asString?.takeIf { it.isNotBlank() } ?: continue
            val flow = user.get("flow")?.asString.orEmpty()

            val streamSettings = obj.getAsJsonObject("streamSettings") ?: continue
            val rawNetwork = streamSettings.get("network")?.asString ?: "tcp"
            val network = if (rawNetwork.equals("splithttp", ignoreCase = true)) "xhttp" else rawNetwork
            val security = streamSettings.get("security")?.asString ?: "none"

            var publicKey = ""
            var fingerprint = "chrome"
            var serverName = ""
            var shortId = ""
            var spiderX = "/"

            if (security.equals("reality", ignoreCase = true)) {
                val realitySettings = streamSettings.getAsJsonObject("realitySettings")
                if (realitySettings != null) {
                    publicKey = realitySettings.get("publicKey")?.asString.orEmpty()
                    fingerprint = realitySettings.get("fingerprint")?.asString ?: "chrome"
                    serverName = realitySettings.get("serverName")?.asString
                        ?: realitySettings.getAsJsonArray("serverNames")?.firstOrNull()?.asString
                        ?: ""
                    shortId = realitySettings.get("shortId")?.asString
                        ?: realitySettings.getAsJsonArray("shortIds")?.firstOrNull()?.asString
                        ?: ""
                    spiderX = realitySettings.get("spiderX")?.asString ?: "/"
                }
            }

            var path = ""
            var host = ""
            var mode = ""
            if (network.equals("xhttp", ignoreCase = true)) {
                val xhttpSettings = streamSettings.getAsJsonObject("xhttpSettings")
                if (xhttpSettings != null) {
                    path = xhttpSettings.get("path")?.asString ?: ""
                    val hostElement = xhttpSettings.get("host")
                    host = when {
                        hostElement == null -> ""
                        hostElement.isJsonArray -> hostElement.asJsonArray.firstOrNull()?.asString.orEmpty()
                        else -> hostElement.asString
                    }
                    mode = xhttpSettings.get("mode")?.asString ?: "packet-up"
                }
            } else if (network.equals("tcp", ignoreCase = true) && security.equals("reality", ignoreCase = true)) {
                path = spiderX
            }

            if (address.isBlank() || uuid.isBlank() ||
                (security.equals("reality", ignoreCase = true) &&
                    (publicKey.isBlank() || serverName.isBlank()))) {
                continue
            }

            val parsedServer = VlessServer(
                id = tag,
                tag = inferFreeNodeLabel(tag, address, servers.size + 1),
                address = address,
                port = port,
                uuid = uuid,
                network = network,
                security = security,
                publicKey = publicKey,
                fingerprint = fingerprint,
                serverName = serverName,
                host = host,
                mode = mode,
                path = path,
                shortId = shortId,
                flow = flow
            )
            servers.add(parsedServer)

            AppLogger.registerSecrets(
                parsedServer.serverName,
                parsedServer.host,
                parsedServer.address,
                parsedServer.path
            )
            AppLogger.i(
                TAG,
                "Free node ${parsedServer.tag}: network=${parsedServer.network}, " +
                    "security=${parsedServer.security}, port=${parsedServer.port}, " +
                    "flow=${if (parsedServer.flow.isBlank()) "flowless" else "vision"}, " +
                    "mode=${parsedServer.mode}, path_present=${parsedServer.path.isNotBlank()}, " +
                    "path_query=${parsedServer.path.contains('?')}"
            )
            } catch (e: Exception) {
                Log.w(TAG, "Skipping malformed free outbound: ${e.message}")
            }
        }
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
            val root = JsonParser.parseString(file.readText()).asJsonObject
            val responseConfig = root.getAsJsonObject("config") ?: root
            val sharedUserId = extractUuid(root.get("v2rayKey")?.asString)
            parseOutbounds(responseConfig, servers, sharedUserId)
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

    private suspend fun fetchFromServerFunction(
        deviceId: String,
        servers: MutableList<VlessServer>
    ): Boolean {
        val baseUrl = com.naua_security_mirage.app.data.supabase.SupabaseConfig.SUPABASE_URL.trimEnd('/')
        val anonKey = com.naua_security_mirage.app.data.supabase.SupabaseConfig.SUPABASE_ANON_KEY
        if (baseUrl.isBlank()) return false
        return kotlinx.coroutines.withTimeoutOrNull(6500L) {
            try {
                val encodedId = java.net.URLEncoder.encode(deviceId, "UTF-8")
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/functions/v1/free-servers?device_id=$encodedId")
                    .get()
                if (anonKey.isNotBlank()) {
                    reqBuilder.header("apikey", anonKey)
                }
                supabaseHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.isSuccessful) {
                        val respBody = response.body?.string()
                        if (!respBody.isNullOrEmpty()) {
                            val root = JsonParser.parseString(respBody).asJsonObject
                            val responseConfig = root.getAsJsonObject("config") ?: root
                            val sharedUserId = extractUuid(root.get("v2rayKey")?.asString)
                            val before = servers.size
                            parseOutbounds(responseConfig, servers, sharedUserId)
                            if (servers.size > before) {
                                lastFetchPanelReachable = true
                                cacheLiveConfig(respBody)
                                AppLogger.i(TAG, "Free server-fn: разобрано узлов: ${servers.size - before}")
                                return@withTimeoutOrNull true
                            }
                        }
                    } else {
                        AppLogger.w(TAG, "Free server-fn: код ${response.code}")
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Free server-fn failed: ${e.message}")
            }
            false
        } ?: false
    }

    private fun inferFreeNodeLabel(rawTag: String, address: String, fallbackIndex: Int): String {
        val trimmed = rawTag.trim()
        // Если сервер уже прислал понятную подпись со страной/флагом — сохраняем её.
        if (trimmed.isNotEmpty() && !trimmed.startsWith("[") && !trimmed.startsWith("Mirage Server", true)) {
            return trimmed
        }
        val hay = "$trimmed $address".lowercase()
        return when {
            Regex("""(?:^|[-_.\s])nl(?:[-_.\s\d]|$)|nether|amster|нидерланд""").containsMatchIn(hay) -> "🇳🇱 Нидерланды"
            Regex("""(?:^|[-_.\s])de(?:[-_.\s\d]|$)|german|frankfurt|германи""").containsMatchIn(hay) -> "🇩🇪 Германия"
            Regex("""(?:^|[-_.\s])fi(?:[-_.\s\d]|$)|finland|helsinki|финлянд""").containsMatchIn(hay) -> "🇫🇮 Финляндия"
            Regex("""(?:^|[-_.\s])fr(?:[-_.\s\d]|$)|france|paris|франци""").containsMatchIn(hay) -> "🇫🇷 Франция"
            Regex("""(?:^|[-_.\s])pl(?:[-_.\s\d]|$)|poland|warsaw|польш""").containsMatchIn(hay) -> "🇵🇱 Польша"
            Regex("""(?:^|[-_.\s])(gb|uk)(?:[-_.\s\d]|$)|london|britain|великобрит""").containsMatchIn(hay) -> "🇬🇧 Великобритания"
            Regex("""(?:^|[-_.\s])ch(?:[-_.\s\d]|$)|swiss|zurich|швейцар""").containsMatchIn(hay) -> "🇨🇭 Швейцария"
            Regex("""(?:^|[-_.\s])se(?:[-_.\s\d]|$)|sweden|stockholm|швеци""").containsMatchIn(hay) -> "🇸🇪 Швеция"
            Regex("""(?:^|[-_.\s])tr(?:[-_.\s\d]|$)|turkey|istanbul|турци""").containsMatchIn(hay) -> "🇹🇷 Турция"
            Regex("""(?:^|[-_.\s])us(?:[-_.\s\d]|$)|america|usa|сша|-x\d+\.""").containsMatchIn(hay) -> "🇺🇸 США"
            else -> "Mirage Server #$fallbackIndex"
        }
    }

    private fun extractUuid(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val trimmed = value.trim()
        val uuidRegex = Regex("""[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}""")
        return uuidRegex.find(trimmed)?.value
    }

    companion object {
        private const val TAG = "VlessKeyRepository"
        private const val CACHE_FILE_NAME = "free_panel_cache.json"
        private const val MAX_CACHE_CHARS = 256 * 1024
        private const val CACHE_AGE_MS = 10 * 60 * 1000L
        private const val CACHE_STALE_MS = 24 * 60 * 60 * 1000L
        private const val MAX_FREE_SERVERS = 6
    }
}