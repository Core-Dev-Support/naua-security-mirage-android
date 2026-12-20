package com.naua_security_mirage.app.data.repository

import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.util.AppLogger
import java.net.DatagramSocket
import java.net.Socket

/**
 * Desktop wrapper around the shared [SharedPingEngine] (TCP + Hysteria 2 QUIC probe,
 * DoH fallback, loss & jitter scoring — identical to Android).
 */
class PingRepository {
    private val engine = SharedPingEngine(
        onDebugLog = { msg -> AppLogger.d(TAG, msg) },
        onWarnLog = { msg -> AppLogger.w(TAG, msg) }
    )

    suspend fun measurePing(
        server: VlessServer,
        timeoutMs: Int = 1500,
        samples: Int = 1,
        protectSocket: ((Socket) -> Unit)? = null,
        protectDatagram: ((DatagramSocket) -> Unit)? = null
    ): Long = engine.measurePing(
        server = server,
        timeoutMs = timeoutMs,
        samples = samples,
        protectDatagram = protectDatagram,
        protectSocket = protectSocket
    )

    suspend fun measureAllPings(
        servers: List<VlessServer>,
        probeTimeoutMs: Int = SharedPingEngine.QUALITY_PROBE_TIMEOUT_MS,
        totalBudgetMs: Long = 3000L,
        samples: Int = 1
    ): List<VlessServer> = engine.measureAllPings(
        servers = servers,
        probeTimeoutMs = probeTimeoutMs,
        totalBudgetMs = totalBudgetMs,
        samples = samples
    )

    fun selectBestServer(servers: List<VlessServer>): VlessServer? =
        engine.selectBestServer(servers)

    companion object {
        private const val TAG = "PingRepository"
    }
}
