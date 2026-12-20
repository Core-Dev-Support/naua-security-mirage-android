package com.naua_security_mirage.app.data.repository

import android.util.Log
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.supabase.SupabaseConfig
import com.naua_security_mirage.app.vpn.MirageVpnService
import java.net.DatagramSocket
import java.net.Socket

/**
 * Android wrapper around the shared [SharedPingEngine], injecting
 * [MirageVpnService.protectSocket] and [MirageVpnService.protectDatagram].
 */
class PingRepository {
    private val engine = SharedPingEngine(
        defaultProtectSocket = { s -> MirageVpnService.protectSocket(s) },
        defaultProtectDatagram = { ds -> MirageVpnService.protectDatagram(ds) },
        dohResolver = { host -> SupabaseConfig.resolveHostDoh(host) },
        onDebugLog = { msg -> Log.d(TAG, msg) },
        onWarnLog = { msg -> Log.w(TAG, msg) }
    )

    suspend fun measurePing(
        server: VlessServer,
        timeoutMs: Int = 1500,
        samples: Int = 1,
        protectDatagram: ((DatagramSocket) -> Unit)? = null,
        protectSocket: ((Socket) -> Unit)? = null
    ): Long = engine.measurePing(
        server = server,
        timeoutMs = timeoutMs,
        samples = samples,
        protectDatagram = protectDatagram,
        protectSocket = protectSocket
    )

    suspend fun measureAllPings(
        servers: List<VlessServer>,
        protectDatagram: ((DatagramSocket) -> Unit)? = null,
        protectSocket: ((Socket) -> Unit)? = null,
        probeTimeoutMs: Int = SharedPingEngine.QUALITY_PROBE_TIMEOUT_MS,
        totalBudgetMs: Long = 3000L,
        samples: Int = 1
    ): List<VlessServer> = engine.measureAllPings(
        servers = servers,
        protectDatagram = protectDatagram,
        protectSocket = protectSocket,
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
