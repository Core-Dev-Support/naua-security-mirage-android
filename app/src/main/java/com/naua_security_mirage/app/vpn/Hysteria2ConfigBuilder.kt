package com.naua_security_mirage.app.vpn

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.naua_security_mirage.app.data.model.VlessServer
import java.security.MessageDigest

/**
 * Pure JVM builder for Xray-core (45cf2898ab12+) Hysteria 2 outbound JSON.
 *
 * Schema notes for Xray-core 45cf2898ab12 (June 2026):
 * - `allowInsecure` was permanently removed (returns PrintRemovedFeatureError).
 *   Server cert verification uses `pinnedPeerCertSha256` when provided.
 * - `hysteriaSettings` accepts only `version`, `auth`, `udpIdleTimeout` (plus
 *   server-side `masquerade`). Legacy `obfs` / `obfsPassword` fields do not
 *   exist in `infra/conf.HysteriaConfig`.
 * - Salamander obfuscation must be configured under `streamSettings.finalmask.udp`.
 */
object Hysteria2ConfigBuilder {

    const val DEFAULT_UDP_IDLE_TIMEOUT_SEC = 60

    fun normalizePinSha256(raw: String): String =
        raw.trim().replace(":", "").replace(" ", "").lowercase()

    fun buildOutbound(
        server: VlessServer,
        resolvedAddress: String = server.address
    ): JsonObject = JsonObject().apply {
        addProperty("tag", "proxy")
        addProperty("protocol", "hysteria")

        add("settings", JsonObject().apply {
            addProperty("version", 2)
            addProperty("address", resolvedAddress.trim())
            addProperty("port", server.port)
        })

        add("streamSettings", JsonObject().apply {
            addProperty("network", "hysteria")
            addProperty("security", server.security.ifBlank { "tls" })

            add("tlsSettings", JsonObject().apply {
                val sni = server.serverName.ifBlank { server.address }.trim()
                addProperty("serverName", sni)
                add("alpn", JsonArray().apply { add("h3") })
                val pin = normalizePinSha256(server.pinSha256)
                if (pin.isNotEmpty()) {
                    addProperty("pinnedPeerCertSha256", pin)
                }
            })

            add("hysteriaSettings", JsonObject().apply {
                addProperty("version", 2)
                addProperty("auth", server.uuid)
                addProperty("udpIdleTimeout", DEFAULT_UDP_IDLE_TIMEOUT_SEC)
            })

            if (server.obfs.equals("salamander", ignoreCase = true) && server.obfsPassword.isNotEmpty()) {
                add("finalmask", JsonObject().apply {
                    add("udp", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("type", "salamander")
                            add("settings", JsonObject().apply {
                                addProperty("password", server.obfsPassword)
                            })
                        })
                    })
                })
            }

            add("sockopt", JsonObject().apply {
                addProperty("domainStrategy", "AsIs")
            })
        })
    }

    /**
     * Produces a secret-free diagnostic summary of a Hysteria 2 outbound JSON.
     */
    fun redactedSummary(outbound: JsonObject, tunMtu: String = "absent"): String {
        val settings = outbound.getAsJsonObject("settings")
        val stream = outbound.getAsJsonObject("streamSettings")
        val tls = stream?.getAsJsonObject("tlsSettings")
        val hy = stream?.getAsJsonObject("hysteriaSettings")
        val udpMasks = stream?.getAsJsonObject("finalmask")?.getAsJsonArray("udp")
        val firstMask = udpMasks?.firstOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
        val maskType = firstMask?.get("type")?.asString ?: "none"
        val maskPasswordLen = firstMask
            ?.getAsJsonObject("settings")
            ?.get("password")
            ?.asString
            ?.length ?: 0

        val auth = hy?.get("auth")?.asString.orEmpty()
        val pin = tls?.get("pinnedPeerCertSha256")?.asString.orEmpty()
        val alpn = tls?.getAsJsonArray("alpn")
            ?.mapNotNull { it.takeIf { e -> e.isJsonPrimitive }?.asString }
            ?.joinToString(",")
            ?.ifEmpty { "absent" }
            ?: "absent"

        return "Config shape [hysteria2]: address=${settings?.get("address")?.asString} " +
            "port=${settings?.get("port")?.asString} " +
            "version=${settings?.get("version")?.asString} " +
            "auth=${fingerprint(auth)} " +
            "udpIdleTimeout=${hy?.get("udpIdleTimeout")?.asString ?: "absent"} " +
            "network=${stream?.get("network")?.asString} " +
            "security=${stream?.get("security")?.asString} " +
            "serverName=${tls?.get("serverName")?.asString ?: "absent"} " +
            "alpn=$alpn " +
            "pinnedPeerCertSha256=${if (pin.isEmpty()) "absent" else "present(len=${pin.length};sha=${shaPrefix(pin)})"} " +
            "finalmask=$maskType${if (maskPasswordLen > 0) "(pwLen=$maskPasswordLen)" else ""} " +
            "mtu=$tunMtu " +
            "outboundTag=${outbound.get("tag")?.asString}"
    }

    private fun fingerprint(value: String): String =
        if (value.isEmpty()) "absent" else "len=${value.length};sha=${shaPrefix(value)}"

    private fun shaPrefix(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(6).joinToString("") { "%02x".format(it) }
    }
}
