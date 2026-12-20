package com.naua_security_mirage.app.data.repository

import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.supabase.MirageSupabaseDns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Shared pure-JVM latency/quality probing engine for both Android and Desktop.
 * Supports VLESS (TCP/XHTTP Reality) and Hysteria 2 (QUIC UDP probe with TCP 443 fallback).
 *
 * Platform-specific socket protection (Android `VpnService.protect`) is injected
 * via constructor lambdas.
 */
class SharedPingEngine(
    private val defaultProtectSocket: ((Socket) -> Unit)? = null,
    private val defaultProtectDatagram: ((DatagramSocket) -> Unit)? = null,
    private val dohResolver: (String) -> List<InetAddress> = { MirageSupabaseDns.resolveHostDoh(it) },
    private val onDebugLog: ((String) -> Unit)? = null,
    private val onWarnLog: ((String) -> Unit)? = null
) {
    private data class CachedAddress(val ip: String, val at: Long)

    private val addressCache = ConcurrentHashMap<String, CachedAddress>()

    suspend fun measurePing(
        server: VlessServer,
        timeoutMs: Int = 1500,
        samples: Int = 1,
        protectDatagram: ((DatagramSocket) -> Unit)? = null,
        protectSocket: ((Socket) -> Unit)? = null
    ): Long = withContext(Dispatchers.IO) {
        val count = samples.coerceAtLeast(1)
        val probes = if (count == 1) {
            listOf(probeOnce(server, timeoutMs, protectSocket, protectDatagram))
        } else {
            coroutineScope {
                (1..count)
                    .map { async { probeOnce(server, timeoutMs, protectSocket, protectDatagram) } }
                    .awaitAll()
            }
        }
        val collected = probes.filterNotNull()
        val result = if (collected.isEmpty()) 9999L else collected.sorted()[collected.size / 2]
        server.pingMs = result
        if (result in 1..9998) {
            onDebugLog?.invoke("Server ${server.tag} ping: ${result}ms from ${collected.size}/$count probes")
        } else {
            onWarnLog?.invoke("Server ${server.tag} unreachable")
        }
        result
    }

    suspend fun measureAllPings(
        servers: List<VlessServer>,
        protectDatagram: ((DatagramSocket) -> Unit)? = null,
        protectSocket: ((Socket) -> Unit)? = null,
        probeTimeoutMs: Int = QUALITY_PROBE_TIMEOUT_MS,
        totalBudgetMs: Long = 3000L,
        samples: Int = 1
    ): List<VlessServer> = coroutineScope {
        withTimeoutOrNull(totalBudgetMs) {
            servers.map { server ->
                async(Dispatchers.IO) {
                    measureQuality(
                        server,
                        protectSocket = protectSocket,
                        protectDatagram = protectDatagram,
                        probeTimeoutMs = probeTimeoutMs,
                        samples = samples
                    )
                    server
                }
            }.awaitAll()
        } ?: servers
    }

    private suspend fun probeOnce(
        server: VlessServer,
        timeoutMs: Int,
        protectSocket: ((Socket) -> Unit)?,
        protectDatagram: ((DatagramSocket) -> Unit)?
    ): Long? = withTimeoutOrNull(timeoutMs.toLong() + 200L) {
        val target = resolveAddress(server.address) ?: return@withTimeoutOrNull null
        val socketProtector = protectSocket ?: defaultProtectSocket
        val datagramProtector = protectDatagram ?: defaultProtectDatagram

        if (server.isHysteria2) {
            var datagramSocket: DatagramSocket? = null
            try {
                datagramSocket = DatagramSocket()
                datagramProtector?.invoke(datagramSocket)
                datagramSocket.soTimeout = timeoutMs.coerceAtLeast(400)
                val start = System.currentTimeMillis()
                datagramSocket.connect(InetSocketAddress(target, server.port))
                // QUIC Initial datagram MUST be >= 1200 bytes per RFC 9000.
                val quicProbe = ByteArray(1200)
                quicProbe[0] = 0xc0.toByte()
                quicProbe[1] = 0x1a.toByte()
                quicProbe[2] = 0x2a.toByte()
                quicProbe[3] = 0x3a.toByte()
                quicProbe[4] = 0x4a.toByte()
                quicProbe[5] = 0x08.toByte()
                for (i in 1..8) quicProbe[5 + i] = i.toByte()
                datagramSocket.send(DatagramPacket(quicProbe, quicProbe.size, target, server.port))
                val buffer = ByteArray(1500)
                datagramSocket.receive(DatagramPacket(buffer, buffer.size))
                val duration = System.currentTimeMillis() - start
                if (duration > 0) return@withTimeoutOrNull duration
            } catch (_: Exception) {
                // Salamander obfs or UDP filtering: fall back to TCP 443 latency.
            } finally {
                try { datagramSocket?.close() } catch (_: Throwable) {}
            }

            val tcpPort = if (server.port != 443) 443 else server.port
            var socket: Socket? = null
            try {
                socket = Socket()
                socketProtector?.invoke(socket)
                val start = System.currentTimeMillis()
                socket.connect(InetSocketAddress(target, tcpPort), timeoutMs)
                val duration = System.currentTimeMillis() - start
                return@withTimeoutOrNull if (duration > 0) duration else 1L
            } catch (_: Exception) {
            } finally {
                try { socket?.close() } catch (_: Throwable) {}
            }
            return@withTimeoutOrNull null
        }

        var socket: Socket? = null
        try {
            socket = Socket()
            socketProtector?.invoke(socket)
            val start = System.currentTimeMillis()
            socket.connect(InetSocketAddress(target, server.port), timeoutMs)
            val duration = System.currentTimeMillis() - start
            if (duration > 0) duration else 1L
        } catch (_: Exception) {
            null
        } finally {
            try { socket?.close() } catch (_: Throwable) {}
        }
    }

    private fun isIpAddress(address: String): Boolean {
        val normalized = address.trim().removePrefix("[").removeSuffix("]")
        if (normalized.isEmpty()) return false
        val octets = normalized.split('.')
        if (octets.size == 4 && octets.all { (it.toIntOrNull() ?: -1) in 0..255 }) return true
        return normalized.contains(":") && normalized.count { it == ':' } >= 2
    }

    private fun resolveAddress(host: String): InetAddress? {
        val key = host.trim()
        if (key.isEmpty()) return null
        if (isIpAddress(key)) {
            return try { InetAddress.getByName(key) } catch (_: Exception) { null }
        }
        val now = System.currentTimeMillis()
        val cached = addressCache[key]
        if (cached != null && now - cached.at < RESOLVE_TTL_MS) {
            return try { InetAddress.getByName(cached.ip) } catch (_: Exception) { null }
        }
        val resolved = try {
            try {
                val all = InetAddress.getAllByName(key)
                all.firstOrNull { it is Inet4Address } ?: all.firstOrNull()
            } catch (_: Exception) {
                val doh = dohResolver(key)
                doh.firstOrNull { it is Inet4Address } ?: doh.firstOrNull()
            }
        } catch (_: Exception) {
            null
        } ?: return null

        val literal = resolved.hostAddress
        if (literal != null) {
            if (addressCache.size > 64) addressCache.clear()
            addressCache[key] = CachedAddress(literal, now)
        }
        return resolved
    }

    private suspend fun measureQuality(
        server: VlessServer,
        protectSocket: ((Socket) -> Unit)?,
        protectDatagram: ((DatagramSocket) -> Unit)?,
        probeTimeoutMs: Int,
        samples: Int
    ) {
        val qualitySamples = mutableListOf<Long>()
        repeat(samples) {
            val duration = probeOnce(server, probeTimeoutMs, protectSocket, protectDatagram)
            if (duration != null) qualitySamples.add(duration)
        }

        server.lossPercent = ((samples - qualitySamples.size) * 100) / samples

        if (qualitySamples.isEmpty()) {
            server.pingMs = 9999L
            server.jitterMs = -1L
            onWarnLog?.invoke("Server ${server.tag} unreachable in $samples probes")
            return
        }

        server.pingMs = qualitySamples.sorted()[qualitySamples.size / 2]
        server.jitterMs = if (qualitySamples.size < 2) {
            0L
        } else {
            qualitySamples.zipWithNext { a, b -> abs(b - a) }.average().toLong()
        }
        onDebugLog?.invoke(
            "Server ${server.tag} median=${server.pingMs}ms loss=${server.lossPercent}% jitter=${server.jitterMs}ms"
        )
    }

    fun selectBestServer(servers: List<VlessServer>): VlessServer? {
        if (servers.isEmpty()) return null
        val reachable = servers.filter { it.pingMs in 1..9998 }
        if (reachable.isEmpty()) return servers.firstOrNull()

        val best = reachable.minByOrNull { score(it) } ?: servers.firstOrNull()
        if (reachable.size > 1 && best != null) {
            onDebugLog?.invoke(
                "Chose ${best.tag} (${best.pingMs}ms loss=${best.lossPercent}%) out of ${reachable.size}"
            )
        }
        return best
    }

    private fun score(server: VlessServer): Double {
        val loss = if (server.lossPercent in 0..100) server.lossPercent else 0
        val jitter = if (server.jitterMs > 0) server.jitterMs else 0L
        return server.pingMs + (loss * LOSS_PENALTY_MS_PER_PERCENT) + jitter
    }

    companion object {
        const val QUALITY_PROBE_TIMEOUT_MS = 700
        const val QUALITY_SAMPLES = 3
        private const val RESOLVE_TTL_MS = 10 * 60 * 1000L
        private const val LOSS_PENALTY_MS_PER_PERCENT = 5.0
    }
}
