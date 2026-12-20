package com.naua_security_mirage.app.data.repository

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.supabase.forMirageSupabase
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Shared free-tier helpers used identically on Android and Windows Desktop:
 * - fetches server-prioritized nodes from `functions/v1/free-servers` (NL first)
 * - labels regions consistently (`🇳🇱 Нидерланды`, `🇺🇸 США`, etc.)
 * - parses Xray outbound arrays with Reality / XHTTP / TCP support
 */
object FreeNodeHelper {
    const val MAX_FREE_SERVERS = 6

    private val supabaseHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .forMirageSupabase()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
            .connectTimeout(2500, TimeUnit.MILLISECONDS)
            .readTimeout(6000, TimeUnit.MILLISECONDS)
            .build()
    }

    private val uuidRegex = Regex(
        """[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}"""
    )

    fun freeNodeKey(server: VlessServer): String =
        listOf(server.address, server.port.toString(), server.uuid).joinToString("|")

    fun extractUuid(value: String?): String? {
        if (value.isNullOrBlank()) return null
        return uuidRegex.find(value.trim())?.value
    }

    fun inferLabel(rawTag: String, address: String, fallbackIndex: Int): String {
        val trimmed = rawTag.trim()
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

    fun parseOutbounds(
        root: JsonObject,
        servers: MutableList<VlessServer>,
        sharedUserId: String? = null,
        onParsed: ((VlessServer) -> Unit)? = null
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
                        (publicKey.isBlank() || serverName.isBlank()))
                ) {
                    continue
                }

                val parsedServer = VlessServer(
                    id = tag,
                    tag = inferLabel(tag, address, servers.size + 1),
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
                onParsed?.invoke(parsedServer)
            } catch (_: Exception) {
                // Skip malformed outbound
            }
        }
    }

    /**
     * Fetches the prioritized free server pool from our Supabase `free-servers`
     * edge function. Returns the raw JSON body on success (for caching), or null.
     */
    suspend fun fetchFromEdge(
        supabaseUrl: String,
        supabaseAnonKey: String,
        deviceId: String
    ): String? {
        val baseUrl = supabaseUrl.trimEnd('/')
        if (baseUrl.isBlank()) return null
        return withTimeoutOrNull(6500L) {
            try {
                val encodedId = URLEncoder.encode(deviceId, "UTF-8")
                val reqBuilder = Request.Builder()
                    .url("$baseUrl/functions/v1/free-servers?device_id=$encodedId")
                    .get()
                if (supabaseAnonKey.isNotBlank()) {
                    reqBuilder.header("apikey", supabaseAnonKey)
                }
                supabaseHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                    if (response.isSuccessful) {
                        response.body?.string()?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    fun parseResponseBody(
        body: String,
        servers: MutableList<VlessServer>,
        onParsed: ((VlessServer) -> Unit)? = null
    ): Int {
        val root = JsonParser.parseString(body).asJsonObject
        val responseConfig = root.getAsJsonObject("config") ?: root
        val sharedUserId = extractUuid(root.get("v2rayKey")?.asString)
        val before = servers.size
        parseOutbounds(responseConfig, servers, sharedUserId, onParsed)
        return servers.size - before
    }
}
