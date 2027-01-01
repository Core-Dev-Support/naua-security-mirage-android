package com.naua_security_mirage.app.vpn

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.TrafficStats
import android.net.VpnService
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import com.naua_security_mirage.app.R
import com.naua_security_mirage.app.data.config.AppConfigRepository
import com.naua_security_mirage.app.data.config.PaidNode
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.model.VpnState
import com.naua_security_mirage.app.data.repository.DeviceIdRepository
import com.naua_security_mirage.app.data.repository.PingRepository
import com.naua_security_mirage.app.data.repository.SettingsRepository
import com.naua_security_mirage.app.data.repository.VlessKeyRepository
import com.naua_security_mirage.app.util.AppLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.net.Socket
import javax.net.ssl.SSLSocket

data class SpeedInfo(
    val downBps: Long = 0L,
    val upBps: Long = 0L,
    val isEnabled: Boolean = true
)

class MirageVpnService : VpnService() {

    private val serviceScope = CoroutineScope(Dispatchers.IO + Job())
    private var connectionJob: Job? = null
    private var pingJob: Job? = null
    private val pingSamples = ArrayDeque<Long>()
    @Volatile
    private var entryProbePingMs = -1L
    private var timerJob: Job? = null
    private var speedJob: Job? = null
    private var watchdogJob: Job? = null
    private var recoveryJob: Job? = null
    private var handoverJob: Job? = null
    private val handoverMutex = Mutex()
    private val failedNodesCooldown = java.util.concurrent.ConcurrentHashMap<String, Long>()
    @Volatile
    private var autoDnsJob: Job? = null
    @Volatile
    private var dropRecoveryAttempts = 0
    @Volatile
    private var userStopped = false
    @Volatile
    private var lastHealthyTrafficAt = 0L

    private var vpnInterface: ParcelFileDescriptor? = null
    private var tunBandwidthLimiter: TunBandwidthLimiter? = null
    private lateinit var notificationManager: VpnNotificationManager
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var vlessKeyRepository: VlessKeyRepository
    private lateinit var pingRepository: PingRepository
    private var xrayController: XrayVpnController? = null

    private var connectivityManager: ConnectivityManager? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var lastKnownNetwork: Network? = null
    @Volatile
    private var lastPrivateDnsWarningAt = 0L

     
    private var establishedTunMtu: Int = 0
    @Volatile
    private var activeSessionIsVip: Boolean = false

    override fun onCreate() {
        super.onCreate()
        serviceInstance = this
        notificationManager = VpnNotificationManager(this)
        settingsRepository = SettingsRepository(this)
        vlessKeyRepository = VlessKeyRepository(this, DeviceIdRepository(this))
        pingRepository = PingRepository()
        xrayController = XrayVpnController(this)
        connectivityManager = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

        serviceScope.launch {
            _vpnState.collect {
                QuickTileCompat.requestVpnTileUpdate(this@MirageVpnService)
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        Log.d(TAG, "onStartCommand action: $action")

        when (action) {
            ACTION_DISCONNECT -> {
                userStopped = true
                dropRecoveryAttempts = 0
                recoveryJob?.cancel()
                stopVpn()
            }
            ACTION_RECONNECT -> {
                reconnectVpn()
            }
            ACTION_CONNECT -> {
                if (_vpnState.value == VpnState.DISCONNECTED) {
                    if (prepare(this) != null) {

                        val initialNotification = notificationManager.buildDisconnectedNotification()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            startForeground(
                                VpnNotificationManager.NOTIFICATION_ID,
                                initialNotification,
                                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                            )
                        } else {
                            startForeground(VpnNotificationManager.NOTIFICATION_ID, initialNotification)
                        }

                        val quickIntent = Intent(this, com.naua_security_mirage.app.ui.MainActivity::class.java).apply {
                            this.action = com.naua_security_mirage.app.ui.MainActivity.ACTION_QUICK_CONNECT
                            putExtra(
                                com.naua_security_mirage.app.ui.MainActivity.EXTRA_QUICK_CONNECT_TOKEN,
                                com.naua_security_mirage.app.util.OneTimeToken.issue()
                            )
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(quickIntent)

                        stopForegroundCompat(true)
                        stopSelf()
                    } else {
                        startVpn()
                    }
                } else {
                    startVpn()
                }
            }
            else -> {
                if (_vpnState.value == VpnState.DISCONNECTED) {
                    if (prepare(this) != null) {

                        val initialNotification = notificationManager.buildDisconnectedNotification()
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                            startForeground(
                                VpnNotificationManager.NOTIFICATION_ID,
                                initialNotification,
                                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                            )
                        } else {
                            startForeground(VpnNotificationManager.NOTIFICATION_ID, initialNotification)
                        }

                        val quickIntent = Intent(this, com.naua_security_mirage.app.ui.MainActivity::class.java).apply {
                            this.action = com.naua_security_mirage.app.ui.MainActivity.ACTION_QUICK_CONNECT
                            putExtra(
                                com.naua_security_mirage.app.ui.MainActivity.EXTRA_QUICK_CONNECT_TOKEN,
                                com.naua_security_mirage.app.util.OneTimeToken.issue()
                            )
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        startActivity(quickIntent)

                        stopForegroundCompat(true)
                        stopSelf()
                    } else {
                        startVpn()
                    }
                } else {
                    startVpn()
                }
            }
        }

        return START_NOT_STICKY
    }

    private fun startVpn() {
        val initialNotification = notificationManager.buildConnectingNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                VpnNotificationManager.NOTIFICATION_ID,
                initialNotification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(VpnNotificationManager.NOTIFICATION_ID, initialNotification)
        }

        if (_vpnState.value == VpnState.CONNECTED || _vpnState.value == VpnState.CONNECTING) {
            return
        }

        _vpnState.value = VpnState.CONNECTING
        AppLogger.i(TAG, "Initiating VPN connection...")
        if (LockdownInspector.isOurAppLocked(this)) {
            AppLogger.w(TAG, "Включена системная блокировка сети без VPN: прямые проверки идут только через туннель")
        }
        captureUnderlyingNetwork()

        // Пул соединений мог сохранить сокеты от прошлого туннеля: они уже
        // мертвы, и первый же запрос к серверу подвиснет до таймаута.
        com.naua_security_mirage.app.data.supabase.SupabaseManager.instance.resetHttpConnections()

        val previousConnectionJob = connectionJob
        connectionJob = serviceScope.launch {

            previousConnectionJob?.cancelAndJoin()
            if (_vpnState.value != VpnState.CONNECTING) return@launch
            captureUnderlyingNetwork()
            val isCellular = isCellularNetwork()
            AppLogger.i(TAG, "Тип сети на старте: ${describeUnderlyingNetwork()}")
            try {
                val selectedPlan = settingsRepository.selectedServerPlan
                val hasSubscription =
                    com.naua_security_mirage.app.data.supabase.SupabaseManager.instance.hasActiveSubscription()
                // The catalogue is server-driven: a paid plan is whatever node id
                // app_config returned. France and Belarus keep their dedicated
                // key paths; every other kind is a generic VLESS node.
                val paidNode = if (hasSubscription) AppConfigRepository.node(selectedPlan) else null
                val isPaidPlan = paidNode != null
                val isBelarusPlan = paidNode?.kind == PaidNode.Kind.BELARUS

                var premeasuredFree: List<VlessServer> = emptyList()
                var freeLoadedCount = 0
                var freeAnyReachable = false
                var freePanelReachable = false
                val bestServer = if (paidNode != null) {
                    resolvePaidNode(paidNode)
                } else {

                    val servers = vlessKeyRepository.getVlessServers()
                    freeLoadedCount = servers.size
                    freePanelReachable = vlessKeyRepository.lastFetchPanelReachable
                    AppLogger.i(TAG, "Loaded ${servers.size} servers. Fast candidate selection...")
                    Log.d(TAG, "Loaded ${servers.size} servers. Fast candidate selection...")

                    // Быстрый выбор узла: если есть закрепленный узел или кэшированный пинг,
                    // подключаемся немедленно (<50 мс), не замораживая старт VPN на 2.5-4 секунды.
                    val preferredKey = settingsRepository.preferredFreeNodeKey
                    val now = System.currentTimeMillis()
                    val pinned = if (!preferredKey.isNullOrBlank()) {
                        servers.firstOrNull { freeNodeKey(it) == preferredKey && (failedNodesCooldown[freeNodeKey(it)] ?: 0L) < now }
                    } else null

                    val hasRecentPing = servers.any { it.pingMs in 1..9998 && (failedNodesCooldown[freeNodeKey(it)] ?: 0L) < now }
                    val fastBest = when {
                        pinned != null -> pinned
                        hasRecentPing -> pickFreeServer(servers)
                        else -> null
                    }

                    val chosenServer = if (fastBest != null) {
                        AppLogger.i(TAG, "Мгновенный выбор узла: ${fastBest.tag} (пинг: ${if (fastBest.pingMs in 1..9998) "${fastBest.pingMs} ms" else "выбран"})")
                        fastBest
                    } else {
                        // Первый запуск без кэша: быстрый зонд первого кандидата с жестким лимитом 400мс
                        val candidate = servers.firstOrNull()
                        if (candidate != null) {
                            withTimeoutOrNull(400L) {
                                pingRepository.measurePing(candidate, timeoutMs = 350, samples = 1)
                            }
                        }
                        pickFreeServer(servers) ?: servers.firstOrNull()
                    }

                    if (chosenServer == null) {
                        AppLogger.e(TAG, "Бесплатные узлы недоступны или список пуст")
                        AppLogger.onUserMessage(getString(R.string.vpn_error_panel_empty))
                        _vpnState.value = VpnState.DISCONNECTED
                        return@launch
                    }

                    // Фоновый замер остальных узлов для бесшовного failover без блокировки подключения
                    serviceScope.launch(Dispatchers.IO) {
                        try {
                            premeasuredFree = pingRepository.measureAllPings(
                                servers,
                                probeTimeoutMs = 600,
                                totalBudgetMs = 3000L,
                                samples = 1
                            )
                        } catch (_: Throwable) {}
                    }

                    val protoServer = chosenServer
                    val bestPingText = if (protoServer.pingMs in 1..9998) "${protoServer.pingMs} ms" else "доступен"
                    AppLogger.i(TAG, "Выбран оптимальный узел: ${protoServer.tag} (протокол: ${protoServer.protocol}/${protoServer.network}, задержка: $bestPingText)")
                    freeAnyReachable = true

                    protoServer
                }


                if (isPaidPlan && bestServer == null) {
                    AppLogger.e(TAG, "Платный узел недоступен, соединение не устанавливается")
                    AppLogger.onUserMessage(getString(R.string.paid_unavailable_later))
                    _vpnState.value = VpnState.DISCONNECTED
                    return@launch
                }
                val selectedServer = bestServer ?: run {
                    AppLogger.e(TAG, "Узел для подключения не выбран")
                    AppLogger.onUserMessage(getString(R.string.vpn_error_panel_empty))
                    _vpnState.value = VpnState.DISCONNECTED
                    return@launch
                }


                captureUnderlyingNetwork()

                pickDnsAutomatically()
                establishedTunMtu = currentTunMtu()
                val builder = Builder()
                    .addAddress("172.19.0.1", 30)
                    .addRoute("0.0.0.0", 0)
                    .addRoute("::", 0)
                    .addDnsServer("1.1.1.1")
                    .addDnsServer("8.8.8.8")
                    .setMtu(establishedTunMtu)
                    .setSession("Mirage VPN")

                AppLogger.i(
            TAG,
            "Физическая сеть: ${describeUnderlyingNetwork()}, " +
                    "MTU туннеля: $establishedTunMtu (${mtuReason(currentNetworkCapabilities())})"
        )

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    builder.setMetered(false)
                }

                if (settingsRepository.isKillSwitchEnabled) {
                    builder.setBlocking(true)
                    val locked = LockdownInspector.isOurAppLocked(this@MirageVpnService)
                    AppLogger.i(TAG, "Защита от утечек: TUN в блокирующем режиме, системная блокировка ${if (locked) "активна" else "выключена"}")
                }

                try {
                    builder.addDisallowedApplication(packageName)
                } catch (e: Throwable) {
                    Log.w(TAG, "addDisallowedApplication self failed: ${e.message}")
                }

                val bypassed = settingsRepository.bypassedAppPackages
                if (bypassed.isNotEmpty()) {
                    AppLogger.i(TAG, "Раздельное туннелирование: исключено приложений из VPN: ${bypassed.size}")
                    if (AI_APP_PACKAGES.any { bypassed.contains(it) }) {
                        AppLogger.w(TAG, "Приложение ИИ исключено из VPN: его проверки увидят прямой IP")
                    }
                    bypassed.forEach { pkg ->
                        try {
                            builder.addDisallowedApplication(pkg)
                        } catch (e: Throwable) {
                            Log.w(TAG, "addDisallowedApplication failed for $pkg: ${e.message}")
                        }
                    }
                } else {
                    AppLogger.i(TAG, "Раздельное туннелирование: туннелируются все приложения устройства")
                }

                val pfd = builder.establish()
                if (pfd == null) {
                    AppLogger.e(TAG, "Failed to establish VPN interface (pfd == null)")
                    Log.e(TAG, "Failed to establish VPN interface")
                    stopVpn(cancelConnectionJob = false)
                    return@launch
                }
                vpnInterface = pfd
                AppLogger.i(TAG, "VPN Tun interface established successfully (FD: ${pfd.fd})")

                val onPaidNode = isPaidPlan
                val paidFallbackCandidates = if (paidNode != null) {
                    resolvePaidNodeFallbackCandidates(paidNode, selectedServer)
                } else {
                    emptyList()
                }
                val tunnelBudgetMs = if (onPaidNode) 90_000L else 60_000L
                var tunnelAttempt = withTimeoutOrNull(tunnelBudgetMs) {
                    openWorkingTunnel(selectedServer, onPaidNode, pfd, premeasuredFree, paidFallbackCandidates)
                }


                if (tunnelAttempt?.first == null && onPaidNode) {
                    if (isBelarusPlan) {
                        // Кэшированный ключ мог устареть после ротации на панели.
                        // После неудачи один раз принудительно перечитываем его.
                        NodeEventStore.record(
                            this@MirageVpnService,
                            NodeEventStore.NODE_BELARUS,
                            NodeEventStore.STATE_DOWN,
                            "tunnel"
                        )
                    }
                    val retryServer = paidNode.let { resolvePaidNode(it, force = true) }
                    if (retryServer != null) {
                        val retryFallbacks = resolvePaidNodeFallbackCandidates(paidNode, retryServer)
                        AppLogger.w(TAG, "Повтор платного подключения с ключом, полученным после обновления панели")
                        tunnelAttempt = withTimeoutOrNull(tunnelBudgetMs) {
                            openWorkingTunnel(retryServer, true, pfd, emptyList(), retryFallbacks)
                        }
                    }
                }
                if (tunnelAttempt == null) {
                    if (isBelarusPlan) {
                        NodeEventStore.record(
                            this@MirageVpnService,
                            NodeEventStore.NODE_BELARUS,
                            NodeEventStore.STATE_DOWN,
                            "tunnel"
                        )
                    }
                    AppLogger.e(TAG, "Превышен лимит времени проверки VPN-узлов — VPN отключается.")
                    stopVpn(cancelConnectionJob = false)
                    return@launch
                }
                val (workingServer, coreStarted) = tunnelAttempt
                if (workingServer == null) {
                    if (isBelarusPlan) {
                        NodeEventStore.record(
                            this@MirageVpnService,
                            NodeEventStore.NODE_BELARUS,
                            NodeEventStore.STATE_DOWN,
                            "tunnel"
                        )
                    }
                    if (LockdownInspector.isOurAppLocked(this@MirageVpnService)) {
                        AppLogger.e(TAG, "Подключение невозможно: включена системная блокировка сети без VPN")
                        AppLogger.onUserMessage(getString(R.string.vpn_error_lockdown))
                    } else if (isPaidPlan) {
                        val reason = if (coreStarted) "ядро запущено, но трафик не подтверждён" else "ядро Xray не запустилось"
                        AppLogger.e(TAG, "Платный узел (${selectedServer.protocol}/${selectedServer.network}) недоступен ($reason) — VPN отключается.")
                        AppLogger.onUserMessage(getString(R.string.paid_unavailable_retry))
                    } else {
                        AppLogger.e(TAG, "Ни один узел не подтвердил передачу трафика — VPN отключается.")
                        val reason = when {
                            freePanelReachable -> getString(R.string.vpn_error_panel_empty)
                            freeLoadedCount == 0 -> getString(R.string.vpn_error_no_internet)
                            !freeAnyReachable -> getString(R.string.vpn_error_nodes_blocked)
                            else -> getString(R.string.vpn_error_no_traffic)
                        }
                        AppLogger.onUserMessage(reason)
                    }
                    stopVpn(cancelConnectionJob = false)
                    return@launch
                }
                _tunnelHealthy.value = true
                lastHealthyTrafficAt = SystemClock.elapsedRealtime()
                val activeServer = workingServer

                if (isBelarusPlan) {
                    NodeEventStore.record(
                        this@MirageVpnService,
                        NodeEventStore.NODE_BELARUS,
                        NodeEventStore.STATE_UP,
                        null
                    )
                }

                _activeServer.value = activeServer
                activeSessionIsVip = isPaidPlan
                _sessionSeconds.value = 0L
                pingSamples.clear()
                val seedPing = if (activeServer.pingMs in 1..9998) {
                    activeServer.pingMs
                } else {
                    entryProbePingMs
                }
                if (seedPing in 1..9998) {
                    _activePing.value = seedPing
                }
                _vpnState.value = VpnState.CONNECTED
                AppLogger.i(TAG, "VPN State changed to CONNECTED. Маршрутизация защищенного трафика через ${activeServer.tag} (Endpoint: Зашифрован)")
                notificationManager.updateConnected(
                    pingMs = _activePing.value,
                    durationStr = "00:00",
                    downBps = 0L,
                    upBps = 0L,
                    isSpeedEnabled = (settingsRepository.speedIntervalSeconds > 0)
                )

                serviceScope.launch(Dispatchers.IO) { checkPrivateDnsCompatibility(pfd) }

                if (seedPing in 1..9998) {
                    AppLogger.i(TAG, "Стартовый пинг сессии: ${seedPing} мс (без ожидания замера)")
                }

                registerNetworkMonitoring()

                dropRecoveryAttempts = 0
                userStopped = false

                startSessionTimer()

                startPeriodicPing(activeServer)

                startSpeedMonitoring()

                startTunnelWatchdog(activeServer)

            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                Log.e(TAG, "Error starting VPN: ${e.message}", e)
                stopVpn(cancelConnectionJob = false)
            }
        }
    }

    private fun pickLinkForProtocol(links: List<String>, preferredProto: String): String? {
        if (links.isEmpty()) return null
        return when (preferredProto) {
            SettingsRepository.PROTOCOL_HYSTERIA2 -> {
                links.firstOrNull { it.startsWith("hysteria2://", true) || it.startsWith("hy2://", true) }
            }
            SettingsRepository.PROTOCOL_XHTTP -> {
                links.firstOrNull { it.contains("type=xhttp", true) || it.contains("xhttp", true) }
                    ?: links.firstOrNull { it.startsWith("vless://", true) }
            }
            SettingsRepository.PROTOCOL_VLESS -> {
                links.firstOrNull { it.startsWith("vless://", true) && !it.contains("type=xhttp", true) }
                    ?: links.firstOrNull { it.startsWith("vless://", true) }
            }
            else -> links.firstOrNull()
        }
    }

    /**
     * Resolves any node listed in `app_config.paid_nodes`.
     *
     * France and Belarus have dedicated key paths because their providers
     * differ. Any other node is generic VLESS: its key is issued by the edge
     * function named in the config, so adding a node is a database change.
     */
    private suspend fun resolvePaidNode(node: PaidNode, force: Boolean = false): VlessServer? {
        val manager = com.naua_security_mirage.app.data.supabase.SupabaseManager.instance
        if (!manager.hasActiveSubscription()) return null
        val preferredProto = settingsRepository.getProtocolForNode(node.id)

        val links = when (node.kind) {
            PaidNode.Kind.FRANCE -> {
                val needForce = force || manager.getFranceLinks().isEmpty() ||
                    (preferredProto == SettingsRepository.PROTOCOL_HYSTERIA2 &&
                        manager.getFranceLinks().none {
                            it.startsWith("hysteria2://", true) || it.startsWith("hy2://", true)
                        })
                if (needForce) {
                    serviceScope.async(Dispatchers.IO) { manager.ensureFranceVlessKey(force = needForce) }.await()
                }
                manager.getFranceLinks()
            }
            PaidNode.Kind.BELARUS, PaidNode.Kind.TURKEY -> {
                val needForce = force || manager.getBelarusLinks().isEmpty() ||
                    (preferredProto == SettingsRepository.PROTOCOL_HYSTERIA2 &&
                        manager.getBelarusLinks().none {
                            it.startsWith("hysteria2://", true) || it.startsWith("hy2://", true)
                        })
                if (needForce) {
                    serviceScope.async(Dispatchers.IO) { manager.ensureBelarusVlessKey(force = needForce) }.await()
                }
                manager.getBelarusLinks()
            }
            PaidNode.Kind.VLESS -> {
                val cachedLinks = manager.getNodeLinks(node.id)
                val needForce = force || cachedLinks.isEmpty() ||
                    (preferredProto == SettingsRepository.PROTOCOL_HYSTERIA2 &&
                        cachedLinks.none {
                            it.startsWith("hysteria2://", true) || it.startsWith("hy2://", true)
                        })
                if (needForce) {
                    serviceScope.async(Dispatchers.IO) { manager.ensureNodeVlessKey(node, force = needForce) }.await()
                }
                manager.getNodeLinks(node.id)
            }
        }

        val matchedUri = pickLinkForProtocol(links, preferredProto)
        if (!matchedUri.isNullOrBlank()) {
            val s = VlessServer.fromUri(matchedUri, node.label())
            if (s != null) {
                AppLogger.i(TAG, "Узел ${node.id}: выбран протокол $preferredProto -> ${s.address}:${s.port} (${s.protocol})")
                return applyFingerprintPreference(s)
            }
        }

        val resolved = when (node.kind) {
            PaidNode.Kind.FRANCE -> resolveFranceServer(node.label())
            PaidNode.Kind.BELARUS, PaidNode.Kind.TURKEY -> {
                val refresh = serviceScope.async(Dispatchers.IO) {
                    manager.ensureBelarusVlessKey(force = force)
                }
                resolveBelarusServer(refresh, node.label())
            }
            PaidNode.Kind.VLESS -> resolveGenericServer(node, force)
        } ?: return null

        return applyProtocolPreference(resolved, preferredProto)
    }

    private fun getCachedPaidNodeLinks(node: PaidNode): List<String> {
        val manager = com.naua_security_mirage.app.data.supabase.SupabaseManager.instance
        return when (node.kind) {
            PaidNode.Kind.FRANCE -> manager.getFranceLinks()
            PaidNode.Kind.BELARUS, PaidNode.Kind.TURKEY -> manager.getBelarusLinks()
            PaidNode.Kind.VLESS -> manager.getNodeLinks(node.id)
        }
    }

    private fun resolvePaidNodeFallbackCandidates(node: PaidNode, primary: VlessServer): List<VlessServer> {
        if (settingsRepository.getProtocolForNode(node.id) != SettingsRepository.PROTOCOL_AUTO) {
            return emptyList()
        }
        val out = mutableListOf<VlessServer>()
        for (raw in getCachedPaidNodeLinks(node)) {
            val parsed = VlessServer.fromUri(raw, node.label()) ?: continue
            val isSame = parsed.address.equals(primary.address, ignoreCase = true) &&
                parsed.port == primary.port &&
                parsed.protocol.equals(primary.protocol, ignoreCase = true)
            if (isSame) continue
            val dup = out.any {
                it.address.equals(parsed.address, ignoreCase = true) &&
                    it.port == parsed.port &&
                    it.protocol.equals(parsed.protocol, ignoreCase = true)
            }
            if (!dup) out += applyFingerprintPreference(parsed)
        }
        if (out.isNotEmpty()) {
            val names = out.joinToString(", ") { "${it.protocol}/${it.network}" }
            AppLogger.i(TAG, "Автопротокол для ${node.id}: подготовлен резерв ($names)")
        }
        return out
    }

    private fun applyProtocolPreference(server: VlessServer, preferredProto: String): VlessServer {
        return when (preferredProto) {
            SettingsRepository.PROTOCOL_HYSTERIA2 -> {
                if (server.isHysteria2) server else {
                    AppLogger.w(TAG, "Для узла '${server.tag}' запрошена Hysteria 2, но узел не имеет Hysteria 2 конфига — подключение через ${server.protocol}")
                    server
                }
            }
            SettingsRepository.PROTOCOL_XHTTP -> {
                if (server.isXhttp) server else server.copy(
                    protocol = "vless",
                    network = "xhttp",
                    mode = "auto"
                )
            }
            SettingsRepository.PROTOCOL_VLESS -> {
                if (!server.isHysteria2 && !server.isXhttp) server else server.copy(
                    protocol = "vless",
                    network = "tcp"
                )
            }
            else -> server
        }
    }

    private suspend fun resolveFranceServer(label: String): VlessServer? {
        val manager = com.naua_security_mirage.app.data.supabase.SupabaseManager.instance
        val cachedKey = manager.getActiveVlessKey()
        val refresh = serviceScope.async(Dispatchers.IO) { manager.ensureFranceVlessKey() }
        val keyBudgetMs = if (cachedKey.isNullOrBlank()) FRANCE_KEY_BUDGET_MS else CACHED_KEY_BUDGET_MS
        val liveKey = withTimeoutOrNull(keyBudgetMs) { refresh.await() }
        if (liveKey.isNullOrBlank()) {
            AppLogger.w(
                TAG,
                "Панель не ответила за ${keyBudgetMs}мс, используется кэшированный ключ; " +
                        "обновление продолжится в фоне"
            )
        }
        val activeKey = manager.getActiveVlessKey()
        val parsedServer = if (!activeKey.isNullOrBlank()) {
            VlessServer.fromUri(activeKey, label)
        } else null

        val server = parsedServer ?: run {
            val clientUuid = manager.getActiveClientUuid()
            if (!com.naua_security_mirage.app.data.supabase.FranceAccessPolicy
                    .mayBuildPaidTunnel(clientUuid)
            ) {
                AppLogger.w(TAG, "У сервера нет ключа для этого аккаунта, платный узел пропущен")
                null
            } else {
                val clientFlow = manager.getActiveClientFlow(clientUuid)
                com.naua_security_mirage.app.data.supabase.SupabaseConfig
                    .getFranceServer(clientUuid, clientFlow)
            }
        }
        return server?.let { applyFingerprintPreference(it) }?.also {
            AppLogger.i(
                TAG,
                "Выбран платный узел: ${it.tag} (${it.address}:${it.port}), " +
                        "flow: '${it.flow}', uuid: ${redactUuid(it.uuid)}"
            )
        }
    }

    private suspend fun resolveGenericServer(node: PaidNode, force: Boolean): VlessServer? {
        val manager = com.naua_security_mirage.app.data.supabase.SupabaseManager.instance
        val cachedKey = manager.getNodeVlessKey(node.id)
        val refresh = serviceScope.async(Dispatchers.IO) {
            manager.ensureNodeVlessKey(node, force = force)
        }
        val budgetMs = if (cachedKey.isNullOrBlank()) FRANCE_KEY_BUDGET_MS else CACHED_KEY_BUDGET_MS
        val liveKey = withTimeoutOrNull(budgetMs) { refresh.await() }
        if (liveKey.isNullOrBlank() && !cachedKey.isNullOrBlank()) {
            AppLogger.w(
                TAG,
                "Панель не ответила за ${budgetMs}мс, используется кэшированный ключ узла ${node.id}; " +
                        "обновление продолжится в фоне"
            )
        }
        val key = liveKey?.takeIf { it.isNotBlank() }
            ?: manager.getNodeVlessKey(node.id)
            ?: cachedKey
        if (key.isNullOrBlank()) {
            AppLogger.w(TAG, "${node.configFunction} не выдал ключ, узел ${node.id} пропущен")
            return null
        }
        val server = VlessServer.fromUri(key, node.label())
        if (server == null) {
            AppLogger.w(TAG, "У узла ${node.id} некорректная VLESS-ссылка, узел пропущен")
            return null
        }
        if (!com.naua_security_mirage.app.data.supabase.FranceAccessPolicy
                .mayBuildGenericPaidTunnel(server.uuid)
        ) {
            AppLogger.w(TAG, "У узла ${node.id} некорректный ключ доступа, узел пропущен")
            return null
        }
        AppLogger.i(
            TAG,
            "Выбран платный узел: ${server.tag} (${server.address}:${server.port}), " +
                    "network=${server.network}, security=${server.security}, " +
                    "uuid: ${redactUuid(server.uuid)}"
        )
        return applyFingerprintPreference(server)
    }

    private suspend fun resolveBelarusServer(
        refresh: Deferred<String?>,
        label: String = com.naua_security_mirage.app.data.supabase.SupabaseConfig.BELARUS_LABEL
    ): VlessServer? {
        val manager = com.naua_security_mirage.app.data.supabase.SupabaseManager.instance
        val cachedKey = manager.getActiveBelarusVlessKey()
        val budgetMs = if (cachedKey.isNullOrBlank()) BELARUS_KEY_BUDGET_MS else CACHED_KEY_BUDGET_MS
        val liveKey = withTimeoutOrNull(budgetMs) { refresh.await() }
        if (liveKey.isNullOrBlank() && !cachedKey.isNullOrBlank()) {
            AppLogger.w(
                TAG,
                "Панель не ответила за ${budgetMs}мс, используется кэшированный ключ Беларуси; " +
                        "обновление продолжится в фоне"
            )
        }
        val key = liveKey?.takeIf { it.isNotBlank() } ?: cachedKey
        val server = if (!key.isNullOrBlank()) {
            com.naua_security_mirage.app.data.model.VlessServer.fromUri(
                key,
                label
            )
        } else {
            null
        }
        if (server == null) {
            AppLogger.w(TAG, "belarus-config не выдал ключ, узел Беларусь пропущен")
            NodeEventStore.record(
                this@MirageVpnService,
                NodeEventStore.NODE_BELARUS,
                NodeEventStore.STATE_DOWN,
                "no_key"
            )
            return null
        }
        if (!com.naua_security_mirage.app.data.supabase.FranceAccessPolicy
                .mayBuildPaidTunnel(server.uuid)
        ) {
            AppLogger.w(TAG, "У узла Беларусь некорректный UUID, платный узел пропущен")
            NodeEventStore.record(
                this@MirageVpnService,
                NodeEventStore.NODE_BELARUS,
                NodeEventStore.STATE_DOWN,
                "bad_key"
            )
            return null
        }
        AppLogger.i(
            TAG,
            "Выбран платный узел: ${server.tag} (${server.address}:${server.port}), " +
                    "network=${server.network}, security=${server.security}, " +
                    "uuid: ${redactUuid(server.uuid)}"
        )
        return server
    }

    private suspend fun openWorkingTunnel(
        preferred: VlessServer,
        isPaidPlan: Boolean,
        pfd: ParcelFileDescriptor,
        premeasuredFree: List<VlessServer> = emptyList(),
        paidFallbackCandidates: List<VlessServer> = emptyList()
    ): Pair<VlessServer?, Boolean> {
        val candidates = mutableListOf(preferred)

        for (extra in paidFallbackCandidates) {
            if (candidates.none {
                    it.address.equals(extra.address, ignoreCase = true) &&
                        it.port == extra.port &&
                        it.protocol.equals(extra.protocol, ignoreCase = true)
                }
            ) {
                candidates += extra
            }
        }

        val isFranceNode = isPaidPlan &&
                preferred.address.equals(
                    com.naua_security_mirage.app.data.supabase.SupabaseConfig.FRANCE_HOST,
                    ignoreCase = true
                )

        if (isFranceNode) {
            try {
                val manager = com.naua_security_mirage.app.data.supabase.SupabaseManager.instance
                val clientUuid = manager.getActiveClientUuid()
                if (!com.naua_security_mirage.app.data.supabase.FranceAccessPolicy.mayBuildPaidTunnel(clientUuid)) {
                    AppLogger.w(TAG, "Резервные входы платного узла пропущены: у сервера нет ключа для аккаунта")
                } else {
                    for (extra in com.naua_security_mirage.app.data.supabase.SupabaseConfig.getFranceServers(clientUuid)
                            .drop(1)) {
                        if (candidates.none { it.address == extra.address && it.port == extra.port }) {
                            candidates += extra
                            AppLogger.i(TAG, "Добавлен резервный вход платного узла: ${extra.address}:${extra.port}")
                        }
                    }
                }
            } catch (e: Throwable) {
                AppLogger.w(TAG, "Не удалось разобрать список входов платного узла: ${e.message}")
            }
        }


        if (!isPaidPlan && premeasuredFree.isNotEmpty()) {
            appendFreeCandidates(candidates, premeasuredFree)
        }

        var coreStarted = false
        for ((index, candidate) in candidates.withIndex()) {
            val server = candidate

            if (isPaidPlan) {

                serviceScope.launch { checkEndpointReachability(server) }
            }

            val isFirstCandidate = (index == 0) && !server.isHysteria2
            val result = attemptTunnel(server, pfd, fastTrack = isFirstCandidate)
            coreStarted = coreStarted || result.coreStarted
            if (!isCurrentTunnel(pfd)) return null to coreStarted

            if (result.trafficFlows) {
                if (index > 0) {
                    AppLogger.i(TAG, "Автоматическое переключение на рабочий узел: ${server.tag}")
                }
                return server to true
            }
            AppLogger.w(TAG, "Узел ${server.tag}: трафик не подтверждён, пробуем следующий узел...")
        }

        if (!isPaidPlan && premeasuredFree.isEmpty()) {
            val freeServers = loadFreeCandidates()
            for (server in freeServers) {
                if (candidates.any { it.address == server.address && it.port == server.port && it.uuid == server.uuid }) {
                    continue
                }
                candidates += server
                val result = attemptTunnel(server, pfd)
                coreStarted = coreStarted || result.coreStarted
                if (!isCurrentTunnel(pfd)) return null to coreStarted
                if (result.trafficFlows && true) {
                    AppLogger.i(TAG, "Автоматическое переключение на рабочий узел: ${server.tag}")
                    return server to true
                }
                AppLogger.w(TAG, "Узел ${server.tag}: трафик не подтверждён, пробуем следующий узел...")
            }
        }

        if (!isPaidPlan && coreStarted) {
            val reachable = candidates.filter { it.pingMs in 1..9998 }
            if (reachable.isNotEmpty()) {
                AppLogger.w(TAG, "Все узлы пройдены без трафика, повторная попытка по отвечающим узлам...")
                delay(1500)
                for (server in reachable) {
                    if (!isCurrentTunnel(pfd)) return null to coreStarted
                    val result = attemptTunnel(server, pfd)
                    coreStarted = coreStarted || result.coreStarted
                    if (!isCurrentTunnel(pfd)) return null to coreStarted
                    if (result.trafficFlows && true) {
                        AppLogger.i(TAG, "Узел ${server.tag} заработал со второй попытки")
                        return server to true
                    }
                    AppLogger.w(TAG, "Узел ${server.tag}: повторная попытка без трафика")
                }
            }
        }
        if (!isPaidPlan) {
            val rotated = rotateFreeKeyAndRetry(candidates, pfd, coreStarted)
            if (rotated?.first != null) return rotated.first to true
            coreStarted = coreStarted || (rotated?.second ?: false)
        }
        return null to coreStarted
    }

    private suspend fun rotateFreeKeyAndRetry(
        candidates: MutableList<VlessServer>,
        pfd: ParcelFileDescriptor,
        coreStarted: Boolean
    ): Pair<VlessServer?, Boolean>? {
        val triedKeys = candidates.map { it.uuid }.toMutableSet()
        val fresh = try {
            vlessKeyRepository.getVlessServers(forceRefresh = true)
        } catch (e: Throwable) {
            AppLogger.w(TAG, "Не удалось обновить ключ бесплатных узлов: ${e.message}")
            emptyList()
        }
        val unseenKeys = fresh.filter { !triedKeys.contains(it.uuid) }
        if (unseenKeys.isEmpty()) {
            AppLogger.w(TAG, "Панель верла прежний ключ, смены идентификатора нет")
            return null
        }

        AppLogger.w(
            TAG,
            "Узлы на прежнем ключе исчерпаны, пробуем ${unseenKeys.size} на новом идентификаторе"
        )
        var anyStarted = coreStarted
        for (server in unseenKeys) {
            if (!isCurrentTunnel(pfd)) return null to anyStarted
            candidates += server
            val result = attemptTunnel(server, pfd)
            anyStarted = anyStarted || result.coreStarted
            if (!isCurrentTunnel(pfd)) return null to anyStarted
            if (result.trafficFlows && true) {
                AppLogger.i(TAG, "Узел ${server.tag} заработал на новом идентификаторе")
                return server to anyStarted
            }
            AppLogger.w(TAG, "Узел ${server.tag} на новом идентификаторе: трафик не подтверждён")
        }
        return null to anyStarted
    }

    private suspend fun checkPrivateDnsCompatibility(pfd: ParcelFileDescriptor) {
        delay(1500)
        if (!isCurrentTunnel(pfd)) return

        val state = PrivateDnsInspector.read(this)
        AppLogger.i(TAG, "Частный DNS: ${PrivateDnsInspector.describe(state)}")

        val enabled = state.mode == PrivateDnsInspector.Mode.STRICT ||
                state.mode == PrivateDnsInspector.Mode.OPPORTUNISTIC
        if (!enabled) return

        val now = System.currentTimeMillis()
        if (now - lastPrivateDnsWarningAt < PRIVATE_DNS_WARNING_COOLDOWN_MS) return
        lastPrivateDnsWarningAt = now
        AppLogger.w(TAG, "Частный DNS включён — рекомендуем Выкл. или Автоматически")
        AppLogger.onUserMessage(getString(R.string.private_dns_conflict))
    }

    private suspend fun loadFreeCandidates(): List<VlessServer> {
        return try {
            val freeServers = vlessKeyRepository.getVlessServers()
            val ordered = if (freeServers.size > 1) {
                pingRepository.measureAllPings(freeServers)
                    .sortedBy { if (it.pingMs in 1..9998) it.pingMs else Long.MAX_VALUE }
            } else {
                freeServers
            }
            AppLogger.i(TAG, "Подготовлено резервных бесплатных узлов: ${ordered.size}")
            ordered
        } catch (e: Throwable) {
            AppLogger.w(TAG, "Не удалось загрузить резервные бесплатные узлы: ${e.message}")
            emptyList()
        }
    }

    private fun appendFreeCandidates(candidates: MutableList<VlessServer>, freeServers: List<VlessServer>) {
        for (server in freeServers) {
            if (candidates.none { it.address == server.address && it.port == server.port && it.uuid == server.uuid }) {
                candidates += server
            }
        }
        AppLogger.i(TAG, "Подготовлено кандидатов для failover: ${candidates.size}")
    }

    private fun freeNodeKey(server: VlessServer): String =
        listOf(server.address, server.port.toString(), server.uuid).joinToString("|")

    private fun pickFreeServer(servers: List<VlessServer>): VlessServer? {
        if (servers.isEmpty()) return null
        val now = System.currentTimeMillis()
        val preferred = settingsRepository.preferredFreeNodeKey
        if (!preferred.isNullOrBlank()) {
            val pinned = servers.firstOrNull { freeNodeKey(it) == preferred }
            if (pinned != null && pinned.pingMs in 1..9998) {
                val expiry = failedNodesCooldown[freeNodeKey(pinned)] ?: 0L
                if (now > expiry) {
                    AppLogger.i(TAG, "Бесплатный узел: используется выбранный ${pinned.tag} (${pinned.pingMs} мс)")
                    return pinned
                } else {
                    AppLogger.w(TAG, "Бесплатный узел: выбранный ${pinned.tag} на кулдауне после сбоя, ищем альтернативу")
                }
            }
            AppLogger.w(TAG, "Бесплатный узел: выбранный узел недоступен, берём лучший автоматически")
        }
        val available = servers.filter { (failedNodesCooldown[freeNodeKey(it)] ?: 0L) < now }
        val pool = if (available.isNotEmpty()) available else servers
        return pingRepository.selectBestServer(pool)
    }

    private class TunnelAttempt(val coreStarted: Boolean, val trafficFlows: Boolean)



    private suspend fun awaitSocksListener(): Boolean = withContext(Dispatchers.IO) {
        val deadline = System.currentTimeMillis() + CORE_SETTLE_MS
        while (System.currentTimeMillis() < deadline) {
            try {
                java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", LocalProxyConfig.port), 120) }
                return@withContext true
            } catch (_: Throwable) {
                delay(25)
            }
        }
        false
    }

     
    private fun applyFingerprintPreference(server: VlessServer): VlessServer {
        // uTLS fingerprints apply to Reality/TCP TLS, not Hysteria 2 QUIC.
        if (server.isHysteria2) return server
        val proven = settingsRepository.franceFingerprintOverride ?: return server
        if (server.fingerprint.equals(proven, ignoreCase = true)) return server
        return server.copy(fingerprint = proven).also {
            AppLogger.i(TAG, "Платный узел: используем сохранённый отпечаток '$proven'")
        }
    }

    private fun isCurrentTunnel(pfd: ParcelFileDescriptor): Boolean {
        return vpnInterface === pfd && _vpnState.value == VpnState.CONNECTING
    }

    private fun redactUuid(uuid: String): String {
        if (uuid.isBlank()) return "отсутствует"
        val tail = uuid.takeLast(4)
        return "********-****-****-****-…$tail"
    }



    private suspend fun checkEndpointReachability(server: VlessServer) {
        // Диагностический зонд не должен конкурировать с самим подключением
        // за сокеты и полосу: даём туннелю подняться первым.
        delay(2_000)
        entryProbePingMs = -1L
        val reachability = pingRepository.measurePing(
            server,
            timeoutMs = 3000,
            protectSocket = { socket ->
                try {
                    protect(socket)
                } catch (t: Throwable) {
                    Log.w(TAG, "protect(socket) failed during reachability probe: ${t.message}")
                }
            },
            protectDatagram = { socket ->
                try {
                    protect(socket)
                } catch (t: Throwable) {
                    Log.w(TAG, "protect(datagramSocket) failed during reachability probe: ${t.message}")
                }
            }
        )
        if (reachability in 1..9998) {
            entryProbePingMs = reachability
            AppLogger.i(TAG, "Платный вход ${server.address}:${server.port} доступен с устройства (${reachability} мс)")
            if (_vpnState.value == VpnState.CONNECTED && _activePing.value !in 1..9998) {
                _activePing.value = reachability
                AppLogger.i(TAG, "Пинг сессии взят из проверки входа: ${reachability} мс")
            }
            if (!server.isHysteria2) {
                probeTlsHandshake(server)
            }
        } else {
            AppLogger.w(
                TAG,
                "Платный вход ${server.address}:${server.port} НЕДОСТУПЕН с этого устройства " +
                        "(сеть не отвечает). Туннель может подняться, но данные не пройдут."
            )
        }
    }



    private fun probeTlsHandshake(server: VlessServer) {
        var raw: Socket? = null
        var tls: SSLSocket? = null
        try {
            // Платформенные trust anchors: зонд не должен принимать любой
            // сертификат, иначе диагностика врёт, а привычка «доверять всем»
            // однажды переедет в боевой путь.
            val context = javax.net.ssl.SSLContext.getInstance("TLS").apply {
                init(null, null, java.security.SecureRandom())
            }

            raw = Socket()
            protect(raw)
            raw.connect(java.net.InetSocketAddress(server.address, server.port), 3000)

            tls = context.socketFactory.createSocket(raw, server.serverName, server.port, false) as SSLSocket
            tls.useClientMode = true
            tls.soTimeout = 5000
            tls.startHandshake()
            val peer = tls.session.peerCertificates.firstOrNull()
            AppLogger.i(
                TAG,
                "TLS до платного входа ${server.address}:${server.port} установлен " +
                        "(сертификат получен, шифр ${tls.session.cipherSuite.substringBefore('_')})"
            )
            if (peer == null) AppLogger.w(TAG, "TLS-сессия без сертификата — проверка неинформативна")
        } catch (t: Throwable) {
            AppLogger.w(
                TAG,
                "TLS до платного входа ${server.address}:${server.port} НЕ ЗАВЕРШАЕТСЯ " +
                        "(${t.javaClass.simpleName}: ${t.message}). TCP проходит, дальше тишина — " +
                        "похоже, путь обрывается на TLS-рукопожатии."
            )
        } finally {
            try { tls?.close() } catch (_: Throwable) {}
            try { raw?.close() } catch (_: Throwable) {}
        }
    }

    @Synchronized
    private fun pickDnsAutomatically() {
        val settingsRepo = com.naua_security_mirage.app.data.repository.SettingsRepository(this)
        if (settingsRepo.selectedDnsId != com.naua_security_mirage.app.data.model.DnsServer.AUTO_ID) {
            if (settingsRepo.selectedDnsId.isNotBlank()) {
                AppLogger.i(TAG, "Автоматический выбор DNS пропущен, вручную выбран ${settingsRepo.selectedDnsId}")
            }
            return
        }
        val age = System.currentTimeMillis() - settingsRepo.autoDnsPickedAt
        val hasPick = settingsRepo.autoDnsPickedId.isNotBlank()
        if (hasPick && age < AUTO_DNS_TTL_MS) return
        if (!hasPick && age < AUTO_DNS_RETRY_MS) return
        if (autoDnsJob?.isActive == true) return

        // Замер DoH занимает до 1.5 с и раньше стоял прямо на пути подключения.
        // Теперь он идёт в фоне: текущая сессия использует уже выбранный DNS
        // или цепочку по умолчанию, а свежий выбор применится к следующей.
        autoDnsJob = serviceScope.launch(Dispatchers.IO) {
            val started = System.currentTimeMillis()
            val winner = try {
                com.naua_security_mirage.app.util.DohTester.pickFastest(
                    com.naua_security_mirage.app.data.model.DnsServer.BUILT_IN
                )
            } catch (t: Throwable) {
                AppLogger.w(TAG, "Автоматический выбор DNS не удался: ${t.javaClass.simpleName}: ${t.message}")
                null
            }
            settingsRepo.autoDnsPickedAt = System.currentTimeMillis()
            if (winner == null) {
                AppLogger.i(TAG, "Автоматический выбор DNS: годных нет, остаётся цепочка по умолчанию")
                return@launch
            }
            settingsRepo.autoDnsPickedId = winner.server.id
            AppLogger.i(
                TAG,
                "Автоматический выбор DNS: ${winner.server.id} за ${winner.latencyMs} мс " +
                    "(замер ${System.currentTimeMillis() - started} мс)"
            )
        }
        AppLogger.i(TAG, "Автоматический выбор DNS запущен в фоне, подключение не ждёт замера")
    }

    private suspend fun attemptTunnel(
        server: VlessServer,
        pfd: ParcelFileDescriptor,
        fastTrack: Boolean = false
    ): TunnelAttempt {
        if (!isCurrentTunnel(pfd)) {
            return TunnelAttempt(coreStarted = false, trafficFlows = false)
        }
        com.naua_security_mirage.app.util.LogHelper.trimXrayLogs(this)
        pickDnsAutomatically()
        AppLogger.i(
            TAG,
            if (server.isHysteria2) {
                "Xray candidate ${server.tag}: protocol=hysteria2, network=${server.network}, " +
                    "security=${server.security}, sni_present=${server.serverName.isNotBlank()}, " +
                    "pin_present=${server.pinSha256.isNotBlank()}, obfs=${server.obfs.ifBlank { "none" }}, " +
                    "obfs_pw_present=${server.obfsPassword.isNotBlank()}"
            } else {
                "Xray candidate ${server.tag}: network=${server.network}, security=${server.security}, " +
                    "pbk_present=${server.publicKey.isNotBlank()}, sni_present=${server.serverName.isNotBlank()}, " +
                    "sid_present=${server.shortId.isNotBlank()}, flow=${if (server.flow.isBlank()) "flowless" else "vision"}" +
                    ", fp=${server.fingerprint}"
            }
        )
        val (started, errorMsg) = xrayController?.startXray(server, resolveXrayTunFd(pfd), currentTunMtu()) ?: Pair(false, "Unknown Error")
        if (!isCurrentTunnel(pfd)) {
            return TunnelAttempt(coreStarted = started, trafficFlows = false)
        }
        if (!started) {
            AppLogger.w(TAG, "Узел ${server.tag} не запустился: ${errorMsg ?: "неизвестная ошибка"}")
            return TunnelAttempt(coreStarted = false, trafficFlows = false)
        }

        if (!awaitSocksListener()) {
            AppLogger.w(TAG, "Узел ${server.tag}: SOCKS-порт не поднялся за ${CORE_SETTLE_MS} мс")
        }
        if (!isCurrentTunnel(pfd)) {
            return TunnelAttempt(coreStarted = true, trafficFlows = false)
        }
        val flows = if (fastTrack) {
            val quickCheck = waitForTrafficFast()
            if (quickCheck) {
                true
            } else {
                val cellular = isCellularNetwork()
                val retryBudget = if (cellular) 1400 else 1000
                AppLogger.i(TAG, "Узел ${server.tag}: быстрое подтверждение не пришло за 800мс, контрольная проверка ${retryBudget}мс...")
                val confirmed = xrayController?.verifyDataPlane(retryBudget) == true
                if (!confirmed) {
                    AppLogger.w(TAG, "Узел ${server.tag}: данные не подтверждены, переключение на следующий узел")
                }
                confirmed
            }
        } else {
            waitForTraffic(server.isHysteria2)
        }
        if (!flows) {
            AppLogger.w(TAG, "Узел ${server.tag}: туннель поднят, но данные не проходят")
        }
        return TunnelAttempt(coreStarted = true, trafficFlows = flows)
    }

    private suspend fun waitForTrafficFast(): Boolean {
        val controller = xrayController ?: return false
        return controller.verifyDataPlane(800)
    }

    private suspend fun waitForTraffic(isHysteria2: Boolean = false): Boolean {
        val controller = xrayController ?: return false
        val cellular = isCellularNetwork()
        val (firstMs, secondMs) = TrafficVerificationBudgets.forTransport(isHysteria2, cellular)
        if (isHysteria2) {
            AppLogger.i(TAG, "Узел: Hysteria 2 — проверка трафика с бюджетами $firstMs + $secondMs мс (первое QUIC-рукопожатие бывает медленным)")
        }
        if (controller.verifyDataPlane(firstMs)) return true
        delay(300)
        return controller.verifyDataPlane(secondMs)
    }

    private fun startSessionTimer(initialSeconds: Long = _sessionSeconds.value) {
        timerJob?.cancel()
        timerJob = serviceScope.launch {
            var seconds = initialSeconds
            while (isActive && _vpnState.value == VpnState.CONNECTED) {
                delay(1000)
                seconds++
                _sessionSeconds.value = seconds

                val minutes = seconds / 60
                val remSeconds = seconds % 60
                val durationStr = String.format("%02d:%02d", minutes, remSeconds)

                val speed = _activeSpeed.value
                notificationManager.updateConnected(
                    pingMs = _activePing.value,
                    durationStr = durationStr,
                    downBps = speed.downBps,
                    upBps = speed.upBps,
                    isSpeedEnabled = (settingsRepository.speedIntervalSeconds > 0)
                )
            }
        }
    }

    private fun startPeriodicPing(server: VlessServer) {
        pingJob?.cancel()
        pingJob = serviceScope.launch {
            pingSamples.clear()
            while (isActive && _vpnState.value == VpnState.CONNECTED) {
                val intervalSec = settingsRepository.autoPingIntervalSeconds
                if (intervalSec <= 0) break

                // Отсчёт начинается до замера: иначе к интервалу добавлялось
                // время самого TCP-замера, и при 3 с настройке пинг обновлялся
                // примерно раз в 5 с.
                val startedAt = SystemClock.elapsedRealtime()
                val waitingForFirst = pingSamples.isEmpty()
                val target = _activeServer.value ?: server

                // Сессионный замер: опрашиваем реальный сквозной RTT через туннель Xray/SOCKS5.
                // При недоступности или первой пробе используем прямой замер TCP.
                val tunnelRtt = xrayController?.measureTunnelRtt(
                    timeoutMs = if (waitingForFirst) 1500 else 2000
                ) ?: -1L

                if (tunnelRtt in 1..9998) {
                    lastHealthyTrafficAt = SystemClock.elapsedRealtime()
                }

                val ping = if (tunnelRtt in 1..9998) {
                    tunnelRtt
                } else {
                    pingRepository.measurePing(
                        target,
                        timeoutMs = if (waitingForFirst) FIRST_PING_TIMEOUT_MS else PING_TIMEOUT_MS,
                        samples = if (waitingForFirst) FIRST_PING_SAMPLES else PING_SAMPLES_PER_MEASUREMENT,
                        protectSocket = { socket ->
                            try {
                                protect(socket)
                            } catch (t: Throwable) {
                                Log.w(TAG, "protect(socket) failed: ${t.message}")
                            }
                        },
                        protectDatagram = { socket ->
                            try {
                                protect(socket)
                            } catch (t: Throwable) {
                                Log.w(TAG, "protect(datagramSocket) failed: ${t.message}")
                            }
                        }
                    )
                }
                if (ping in 1..9998) {
                    if (pingSamples.size >= PING_HISTORY) pingSamples.removeFirst()
                    pingSamples.addLast(ping)
                    val ordered = pingSamples.sorted()
                    _activePing.value = ordered[ordered.size / 2]
                } else {
                    AppLogger.w(
                        TAG,
                        if (waitingForFirst) {
                            "Автопинг узла ${target.tag}: первая проба не ответила, повтор через ${FIRST_PING_RETRY_MS}мс"
                        } else {
                            "Автопинг узла ${target.tag} не ответил"
                        }
                    )
                    if (waitingForFirst) {
                        delay(FIRST_PING_RETRY_MS)
                    }
                }
                if (!isActive || _vpnState.value != VpnState.CONNECTED) break
                val elapsed = SystemClock.elapsedRealtime() - startedAt
                delay((intervalSec * 1000L - elapsed).coerceAtLeast(MIN_PING_GAP_MS))
            }
        }
    }

    private fun startSpeedMonitoring() {
        speedJob?.cancel()
        speedJob = serviceScope.launch {
            val myUid = android.os.Process.myUid()
            var lastRx = TrafficStats.getUidRxBytes(myUid)
            var lastTx = TrafficStats.getUidTxBytes(myUid)
            var useTotal = false
            if (lastRx == TrafficStats.UNSUPPORTED.toLong() || lastTx == TrafficStats.UNSUPPORTED.toLong()) {
                lastRx = TrafficStats.getTotalRxBytes()
                lastTx = TrafficStats.getTotalTxBytes()
                useTotal = true
            }
            var lastTime = System.currentTimeMillis()

            while (isActive && _vpnState.value == VpnState.CONNECTED) {
                val intervalSec = settingsRepository.speedIntervalSeconds
                if (intervalSec <= 0) {
                    _activeSpeed.value = SpeedInfo(0L, 0L, isEnabled = false)
                    break
                }

                delay(intervalSec * 1000L)
                if (!isActive || _vpnState.value != VpnState.CONNECTED) break

                val now = System.currentTimeMillis()
                val currentRx = if (useTotal) TrafficStats.getTotalRxBytes() else TrafficStats.getUidRxBytes(myUid)
                val currentTx = if (useTotal) TrafficStats.getTotalTxBytes() else TrafficStats.getUidTxBytes(myUid)

                val dtSec = (now - lastTime) / 1000.0
                if (dtSec > 0 && currentRx >= lastRx && currentTx >= lastTx) {
                    val downBps = ((currentRx - lastRx) / dtSec).toLong().coerceAtLeast(0L)
                    val upBps = ((currentTx - lastTx) / dtSec).toLong().coerceAtLeast(0L)
                    _activeSpeed.value = SpeedInfo(downBps, upBps, isEnabled = true)
                }

                lastRx = currentRx
                lastTx = currentTx
                lastTime = now
            }
        }
    }

    private fun scheduleRecoveryAfterDrop() {
        if (userStopped) return
        recoveryJob?.cancel()

        dropRecoveryAttempts++
        if (dropRecoveryAttempts > MAX_DROP_RECOVERIES) {
            AppLogger.e(
                TAG,
                "Автовосстановление не помогло за $MAX_DROP_RECOVERIES попыток — отключаюсь"
            )
            AppLogger.onUserMessage(getString(R.string.tunnel_stuck))
            _tunnelHealthy.value = false
            userStopped = true
            stopVpn(cancelConnectionJob = false)
            return
        }

        // Помечаем упавший узел во временный кулдаун (60с), чтобы не циклиться на нем же
        _activeServer.value?.let { failed ->
            val key = freeNodeKey(failed)
            failedNodesCooldown[key] = System.currentTimeMillis() + 60_000L
            AppLogger.w(TAG, "Узел ${failed.tag} помечен на кулдаун 60с для выбора альтернативы")
        }

        val backoffMs = (DROP_RECOVERY_BACKOFF_MS * dropRecoveryAttempts).coerceAtMost(MAX_DROP_RECOVERY_BACKOFF_MS)
        AppLogger.w(
            TAG,
            "Обрыв туннеля: автовосстановление, попытка $dropRecoveryAttempts через ${backoffMs / 1000} с"
        )
        _tunnelHealthy.value = false
        _vpnState.value = VpnState.CONNECTING

        recoveryJob = serviceScope.launch {
            delay(backoffMs)
            if (!isActive || userStopped) return@launch

            XrayVpnController.clearResolvedHostCache()

            // Мягкий перезапуск ядра без разрушения TUN (Zero-Drop).
            // Для платных пользователей НИКОГДА не переключаемся на бесплатные узлы.
            val pfd = vpnInterface
            if (pfd != null && !settingsRepository.isKillSwitchEnabled) {
                if (!isFreePlanActive()) {
                    val paidNode = AppConfigRepository.node(settingsRepository.selectedServerPlan)
                    val retryList = mutableListOf<VlessServer>()
                    _activeServer.value?.let { retryList += it }
                    if (paidNode != null) {
                        val primary = resolvePaidNode(paidNode, force = false)
                        if (primary != null && retryList.none {
                                it.address.equals(primary.address, true) &&
                                    it.port == primary.port &&
                                    it.protocol.equals(primary.protocol, true)
                            }
                        ) {
                            retryList += primary
                        }
                        val seed = primary ?: _activeServer.value
                        if (seed != null) {
                            for (alt in resolvePaidNodeFallbackCandidates(paidNode, seed)) {
                                if (retryList.none {
                                        it.address.equals(alt.address, true) &&
                                            it.port == alt.port &&
                                            it.protocol.equals(alt.protocol, true)
                                    }
                                ) {
                                    retryList += alt
                                }
                            }
                        }
                    }
                    for (candidate in retryList) {
                        if (!isActive || userStopped || vpnInterface !== pfd) return@launch
                        AppLogger.i(TAG, "Сторож: мягкий перезапуск платного узла ${candidate.tag} (${candidate.protocol}/${candidate.network})...")
                        xrayController?.stopXray()
                        delay(200)
                        val (started, _) = xrayController?.startXray(candidate, resolveXrayTunFd(pfd), currentTunMtu()) ?: Pair(false, "Unknown")
                        if (started && awaitSocksListener() && waitForTraffic(candidate.isHysteria2)) {
                            _activeServer.value = candidate
                            _tunnelHealthy.value = true
                            lastHealthyTrafficAt = SystemClock.elapsedRealtime()
                            _vpnState.value = VpnState.CONNECTED
                            dropRecoveryAttempts = 0
                            startSessionTimer(_sessionSeconds.value)
                            startSpeedMonitoring()
                            startPeriodicPing(candidate)
                            startTunnelWatchdog(candidate)
                            AppLogger.i(TAG, "Сторож: платный туннель восстановлен (${candidate.protocol}/${candidate.network})!")
                            return@launch
                        }
                    }
                } else {
                    val allServers = try { vlessKeyRepository.getVlessServers() } catch (_: Throwable) { emptyList() }
                    val now = System.currentTimeMillis()
                    val nextCandidate = allServers.firstOrNull { s ->
                        val expiry = failedNodesCooldown[freeNodeKey(s)] ?: 0L
                        now > expiry
                    } ?: allServers.firstOrNull()

                    if (nextCandidate != null) {
                        AppLogger.i(TAG, "Сторож: мягкое переключение на альтернативный узел ${nextCandidate.tag}...")
                        xrayController?.stopXray()
                        delay(200)
                        val (started, _) = xrayController?.startXray(nextCandidate, resolveXrayTunFd(pfd), currentTunMtu()) ?: Pair(false, "Unknown")
                        if (started && awaitSocksListener() && waitForTraffic(nextCandidate.isHysteria2)) {
                            _activeServer.value = nextCandidate
                            _tunnelHealthy.value = true
                            lastHealthyTrafficAt = SystemClock.elapsedRealtime()
                            _vpnState.value = VpnState.CONNECTED
                            dropRecoveryAttempts = 0
                            startSessionTimer(_sessionSeconds.value)
                            startSpeedMonitoring()
                            startPeriodicPing(nextCandidate)
                            startTunnelWatchdog(nextCandidate)
                            AppLogger.i(TAG, "Сторож: туннель успешно самоисцелился на узле ${nextCandidate.tag}!")
                            return@launch
                        }
                    }
                }
            }

            stopVpn(cancelConnectionJob = false)
            delay(300)
            if (!isActive || userStopped) return@launch
            startVpn()
        }
    }

    private fun startTunnelWatchdog(server: VlessServer) {
        watchdogJob?.cancel()
        handoverJob?.cancel()
        watchdogJob = serviceScope.launch {
            var failures = 0
            while (isActive && _vpnState.value == VpnState.CONNECTED) {
                delay(WATCHDOG_INTERVAL_MS)
                if (!isActive || _vpnState.value != VpnState.CONNECTED) break

                // Если периодический RTT-пинг уже подтвердил трафик внутри туннеля —
                // пропускаем лишний пробовый запрос, не нагружая Hysteria 2 и батарею.
                if (SystemClock.elapsedRealtime() - lastHealthyTrafficAt < WATCHDOG_INTERVAL_MS) {
                    failures = 0
                    continue
                }

                val probeMs = if (server.isHysteria2) 8000 else WATCHDOG_PROBE_MS
                val alive = withContext(Dispatchers.IO) {
                    xrayController?.verifyDataPlane(probeMs) == true
                }
                if (alive) {
                    lastHealthyTrafficAt = SystemClock.elapsedRealtime()
                    if (failures > 0) {
                        AppLogger.i(TAG, "Туннель ожил после $failures неудачных проверок")
                    }
                    failures = 0
                    continue
                }

                failures++
                AppLogger.w(
                    TAG,
                    "Сторож: узел ${server.tag} не передаёт трафик, неудачных проверок подряд: $failures"
                )
                if (failures >= WATCHDOG_MAX_FAILURES) {
                    AppLogger.e(
                        TAG,
                        "Сторож: туннель признан нерабочим после $failures проверок — восстанавливаю"
                    )
                    scheduleRecoveryAfterDrop()
                    return@launch
                }
            }
        }
    }

    private fun isFreePlanActive(): Boolean {
        val selectedPlan = settingsRepository.selectedServerPlan
        val hasSub = com.naua_security_mirage.app.data.supabase.SupabaseManager.instance.hasActiveSubscription()
        return !(hasSub && AppConfigRepository.node(selectedPlan) != null)
    }

    private fun resolveXrayTunFd(pfd: ParcelFileDescriptor): Int {
        tunBandwidthLimiter?.stop()
        tunBandwidthLimiter = null
        if (!isFreePlanActive()) return pfd.fd
        val limiter = TunBandwidthLimiter(
            realTunFd = pfd.fileDescriptor,
            maxBytesPerSec = TunBandwidthLimiter.FREE_PLAN_75_MBPS_BYTES_PER_SEC
        )
        val limitedFd = limiter.start()
        return if (limitedFd != null) {
            tunBandwidthLimiter = limiter
            limitedFd
        } else {
            pfd.fd
        }
    }

    private fun stopVpn(cancelConnectionJob: Boolean = true, stopService: Boolean = true) {
        if (_vpnState.value == VpnState.DISCONNECTED && vpnInterface == null) {
            AppLogger.d(TAG, "Повторная остановка пропущена: туннель уже закрыт")
            if (stopService) stopSelf()
            return
        }

        _vpnState.value = VpnState.DISCONNECTING
        if (settingsRepository.isStatusNotificationEnabled) {
            notificationManager.showDisconnecting()
        }
        unregisterNetworkMonitoring()
        if (cancelConnectionJob) connectionJob?.cancel()
        pingJob?.cancel()
        timerJob?.cancel()
        speedJob?.cancel()
        watchdogJob?.cancel()
        handoverJob?.cancel()

        try {
            xrayController?.stopXray()
        } catch (e: Throwable) {
            Log.e(TAG, "Error stopping Xray: ${e.message}")
        }
        tunBandwidthLimiter?.stop()
        tunBandwidthLimiter = null
        // Xray уже закрыл журналы — теперь их можно безопасно подрезать.
        com.naua_security_mirage.app.util.LogHelper.enforceLogBudget(this)

        val interfaceToClose = vpnInterface
        vpnInterface = null
        try {
            interfaceToClose?.close()
        } catch (e: Throwable) {
            Log.e(TAG, "Error closing VPN interface: ${e.message}")
        }

        stopForegroundCompat(true)
        if (settingsRepository.isStatusNotificationEnabled) {
            notificationManager.showDisconnected()
        } else {
            notificationManager.cancelNotification()
        }

        _vpnState.value = VpnState.DISCONNECTED
        _activePing.value = -1L
        pingSamples.clear()
        val finishedServerObj = _activeServer.value
        val finishedServer = finishedServerObj?.tag
        val finishedSeconds = _sessionSeconds.value
        if (finishedServer != null && finishedServerObj != null) {
            val protoLabel = when {
                finishedServerObj.isHysteria2 -> "Hysteria 2"
                finishedServerObj.isXhttp -> "XHTTP"
                else -> finishedServerObj.network.uppercase()
            }
            com.naua_security_mirage.app.data.SessionJournal.add(
                this,
                finishedServer,
                finishedSeconds,
                protocol = protoLabel,
                isVip = activeSessionIsVip
            )
        }
        activeSessionIsVip = false
        _sessionSeconds.value = 0L
        _activeSpeed.value = SpeedInfo(0L, 0L, isEnabled = false)
        _activeServer.value = null
        _tunnelHealthy.value = false

        establishedTunMtu = 0
        AppLogger.i(TAG, "VPN disconnected. Tunnel closed and session ended.")

        if (stopService) stopSelf()
    }

    override fun onDestroy() {
        super.onDestroy()
        stopVpn()
        serviceInstance = null
    }



    override fun onRevoke() {
        AppLogger.w(TAG, "Разрешение VPN отозвано системой — ядро Xray и туннель останавливаются")
        try {
            serviceScope.launch {
                stopVpn()
            }
        } catch (e: Throwable) {
            Log.e(TAG, "onRevoke cleanup failed: ${e.message}")
        }

        runCatching { xrayController?.stopXray() }
        runCatching { vpnInterface?.close() }
        vpnInterface = null
        establishedTunMtu = 0
        _vpnState.value = VpnState.DISCONNECTED
        _tunnelHealthy.value = false
        _activeServer.value = null
        super.onRevoke()
    }

    private fun stopForegroundCompat(removeNotification: Boolean = true) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(if (removeNotification) STOP_FOREGROUND_REMOVE else STOP_FOREGROUND_DETACH)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(removeNotification)
        }
    }


    private fun captureUnderlyingNetwork() {
        try {
            val cm = connectivityManager ?: return
            lastKnownNetwork = cm.activeNetwork
        } catch (_: Throwable) {

        }
    }

    private fun isCellularNetwork(): Boolean {
        return try {
            val cm = connectivityManager ?: return false
            val caps = lastKnownNetwork?.let { cm.getNetworkCapabilities(it) } ?: return false
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        } catch (_: Throwable) {
            false
        }
    }

    private fun currentNetworkCapabilities(): NetworkCapabilities? {
        return try {
            val cm = connectivityManager ?: return null
            lastKnownNetwork?.let { cm.getNetworkCapabilities(it) }
        } catch (_: Throwable) {
            null
        }
    }

    private fun currentTunMtu(): Int {
        val frozen = establishedTunMtu
        if (frozen > 0) return frozen
        return tunMtuFor(currentNetworkCapabilities())
    }

    private fun tunMtuFor(caps: NetworkCapabilities?): Int {
        if (caps == null) return TUN_MTU_WIFI
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return TUN_MTU_CELLULAR
        val kbps = caps.linkDownstreamBandwidthKbps
        if (kbps in 1 until WEAK_LINK_KBPS) return TUN_MTU_CELLULAR
        return TUN_MTU_WIFI
    }

    private fun mtuReason(caps: NetworkCapabilities?): String {
        if (caps == null) return "сеть не определена, базовое значение"
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) return "мобильная сеть"
        val kbps = caps.linkDownstreamBandwidthKbps
        if (kbps in 1 until WEAK_LINK_KBPS) return "слабый канал ${kbps}kbps"
        return "стабильный канал"
    }

     
    private fun describeUnderlyingNetwork(): String {
        return try {
            val cm = connectivityManager ?: return "unknown"
            val network = lastKnownNetwork ?: return "unknown"
            val caps = cm.getNetworkCapabilities(network) ?: return "unknown"
            val transport = when {
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
                else -> "other"
            }
            val downstream = caps.linkDownstreamBandwidthKbps
            "$transport${if (downstream > 0) " ${downstream}kbps" else ""}"
        } catch (_: Throwable) {
            "unknown"
        }
    }

    private fun registerNetworkMonitoring() {
        unregisterNetworkMonitoring()
        try {
            val cm = connectivityManager ?: return
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                .build()

            networkCallback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    handleUnderlyingNetworkAvailable(network)
                }

                override fun onLost(network: Network) {
                    if (lastKnownNetwork != network) return

                    lastKnownNetwork = null
                    if (_vpnState.value == VpnState.CONNECTED) {
                        if (settingsRepository.isKillSwitchEnabled) {
                            if (LockdownInspector.isOurAppLocked(this@MirageVpnService)) {
                                AppLogger.w(TAG, "Связь с сетью потеряна! Системная блокировка удерживает трафик, утечка предотвращена.")
                            } else {
                                AppLogger.w(TAG, "Связь с сетью потеряна! Системная блокировка выключена: возможна утечка вне туннеля.")
                            }
                        } else {
                            AppLogger.w(TAG, "Связь с сетью потеряна. Ожидание восстановления соединения...")
                        }
                    }

                    // Wi-Fi мог отключиться, а мобильная сеть уже доступна.
                    // Без этого туннель оставался бы привязанным к потерянной сети.
                    val replacement = pickBestUnderlyingNetwork()
                    if (replacement != null) {
                        lastKnownNetwork = replacement
                        applyUnderlyingNetwork(replacement)
                        if (_vpnState.value == VpnState.CONNECTED) {
                            handleNetworkHandover(replacement)
                        }
                    }
                }
            }
            cm.registerNetworkCallback(request, networkCallback!!)

            // Сразу выбираем лучшую доступную сеть: Wi-Fi/Ethernet важнее
            // мобильной. Иначе onAvailable для 4G мог привязать туннель к
            // мобильной сети, хотя Wi-Fi уже подключён.
            pickBestUnderlyingNetwork()?.let { network ->
                lastKnownNetwork = network
                applyUnderlyingNetwork(network)
            }
        } catch (e: Throwable) {
            Log.w(TAG, "registerNetworkCallback failed: ${e.message}")
        }
    }

    private fun handleUnderlyingNetworkAvailable(network: Network) {
        val cm = connectivityManager ?: return
        val previous = lastKnownNetwork
        val previousCaps = previous?.let { cm.getNetworkCapabilities(it) }
        val newCaps = cm.getNetworkCapabilities(network)
        val previousUsable = previous?.let { isStillUsable(it) } ?: true

        // Не переключаемся с рабочего Wi-Fi на мобильную сеть только потому,
        // что Android сообщил о ней вторым onAvailable. Обратное направление
        // (4G -> Wi-Fi) разрешено: там ранг сети выше.
        if (previous != null && previous != network && previousUsable &&
            transportRank(newCaps) <= transportRank(previousCaps)
        ) {
            return
        }

        val isUpgrade = previous != null && transportRank(newCaps) > transportRank(previousCaps)
        val switched = HandoverPolicy.shouldRestartTunnel(
            hadPreviousNetwork = previous != null,
            sameNetworkObject = previous == network,
            previousStillUsable = previousUsable,
            tunnelConnected = _vpnState.value == VpnState.CONNECTED,
            upgradeTransport = isUpgrade
        )
        if (switched) {
            AppLogger.i(TAG, "Смена активной сети (Handover). Перезапуск туннеля...")
            handleNetworkHandover(network)
        }
        lastKnownNetwork = network
        applyUnderlyingNetwork(network)
    }

    private fun applyUnderlyingNetwork(network: Network) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
            try {
                setUnderlyingNetworks(arrayOf(network))
            } catch (e: Throwable) {
                Log.w(TAG, "setUnderlyingNetworks failed: ${e.message}")
            }
        }
    }

    private fun transportRank(caps: NetworkCapabilities?): Int {
        if (caps == null) return 0
        return when {
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 3
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 2
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> 1
            else -> 0
        }
    }

    // getAllNetworks is deprecated, but it is still the only one-shot way to
    // find the non-VPN network under the tunnel on API 31+.
    @Suppress("DEPRECATION")
    private fun pickBestUnderlyingNetwork(): Network? {
        val cm = connectivityManager ?: return null
        return try {
            val candidates = (cm.allNetworks.toList() + listOfNotNull(cm.activeNetwork)).distinct()
            candidates
                .mapNotNull { network ->
                    val caps = cm.getNetworkCapabilities(network) ?: return@mapNotNull null
                    if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) ||
                        !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
                    ) {
                        return@mapNotNull null
                    }
                    network to transportRank(caps)
                }
                .maxByOrNull { it.second }
                ?.first
        } catch (_: Throwable) {
            null
        }
    }


    private fun isStillUsable(network: Network): Boolean {
        return try {
            val cm = connectivityManager ?: return true
            val caps = cm.getNetworkCapabilities(network) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Throwable) {

            true
        }
    }

    private fun unregisterNetworkMonitoring() {        try {
            networkCallback?.let { connectivityManager?.unregisterNetworkCallback(it) }
        } catch (_: Throwable) {}
        networkCallback = null
        lastKnownNetwork = null
    }

    private fun handleNetworkHandover(newNetwork: Network) {
        if (_vpnState.value != VpnState.CONNECTED && _vpnState.value != VpnState.CONNECTING) return
        handoverJob?.cancel()
        handoverJob = serviceScope.launch {
            delay(HANDOVER_DEBOUNCE_MS)
            if (!isActive || (_vpnState.value != VpnState.CONNECTED && _vpnState.value != VpnState.CONNECTING)) return@launch

            handoverMutex.withLock {
                try {
                    if (settingsRepository.isKillSwitchEnabled) {
                        AppLogger.i(TAG, "Kill Switch: переключение туннеля на новую сеть без разрыва интерфейса (Zero Leak)...")
                    }

                    xrayController?.stopXray()
                    delay(150)

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP_MR1) {
                        try {
                            setUnderlyingNetworks(arrayOf(newNetwork))
                        } catch (_: Throwable) {}
                    }

                    XrayVpnController.clearResolvedHostCache()
                    val pfd = vpnInterface
                    val server = _activeServer.value ?: vlessKeyRepository.getVlessServers().firstOrNull()
                    if (server != null && pfd != null && vpnInterface === pfd && _vpnState.value == VpnState.CONNECTED) {
                        val (started, errorMsg) = xrayController?.startXray(server, resolveXrayTunFd(pfd), currentTunMtu()) ?: Pair(false, "Unknown")
                        val trafficOk = started && awaitSocksListener() && waitForTraffic(server.isHysteria2)
                        if (trafficOk) {
                            _tunnelHealthy.value = true
                            lastHealthyTrafficAt = SystemClock.elapsedRealtime()
                            _vpnState.value = VpnState.CONNECTED
                            startSessionTimer(_sessionSeconds.value)
                            startSpeedMonitoring()
                            startPeriodicPing(server)
                            startTunnelWatchdog(server)
                            AppLogger.i(TAG, "Туннель успешно переподключен на новой сети!")
                        } else {
                            AppLogger.w(TAG, "Ошибка переподключения туннеля на новой сети: $errorMsg — запускаю восстановление")
                            if (!userStopped && vpnInterface === pfd) {
                                scheduleRecoveryAfterDrop()
                            } else {
                                stopVpn()
                            }
                        }
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    AppLogger.e(TAG, "Ошибка при смене сети: ${e.message}", e)
                    stopVpn()
                }
            }
        }
    }


    private fun reconnectVpn() {
        if (_vpnState.value == VpnState.DISCONNECTED) {
            startVpn()
            return
        }
        AppLogger.i(TAG, "Запрос на переподключение VPN к выбранному серверу...")
        _vpnState.value = VpnState.CONNECTING

        val previousConnectionJob = connectionJob
        connectionJob = serviceScope.launch {
            previousConnectionJob?.cancelAndJoin()
            if (_vpnState.value != VpnState.CONNECTING) return@launch
            try {

                xrayController?.stopXray()
                delay(200)

                val reconnectPlan = settingsRepository.selectedServerPlan
                val reconnectHasSubscription =
                    com.naua_security_mirage.app.data.supabase.SupabaseManager.instance.hasActiveSubscription()
                val reconnectNode =
                    if (reconnectHasSubscription) AppConfigRepository.node(reconnectPlan) else null
                val isPaidPlan = reconnectNode != null
                val isBelarusPlan = reconnectNode?.kind == PaidNode.Kind.BELARUS

                val newServer = if (reconnectNode != null) {
                    resolvePaidNode(reconnectNode)?.also {
                        AppLogger.i(
                            TAG,
                            "Выбран платный узел для переподключения: ${it.tag} " +
                                    "(${it.address}:${it.port}), uuid: ${redactUuid(it.uuid)}"
                        )
                    }
                } else {
                    val servers = vlessKeyRepository.getVlessServers()
                    val measured = pingRepository.measureAllPings(servers)
                    val best = pickFreeServer(measured)
                    if (best != null) {
                        AppLogger.i(TAG, "Выбран оптимальный бесплатный узел для переподключения: ${best.tag}")
                    }
                    best
                }

                val pfd = vpnInterface
                val reconnectTarget = newServer
                if (pfd != null && reconnectTarget == null) {
                    if (isBelarusPlan) {
                        NodeEventStore.record(
                            this@MirageVpnService,
                            NodeEventStore.NODE_BELARUS,
                            NodeEventStore.STATE_DOWN,
                            "no_key"
                        )
                    }
                    AppLogger.e(TAG, "Узел недоступен для переподключения")
                    AppLogger.onUserMessage(if (isPaidPlan) getString(R.string.paid_unavailable_later) else getString(R.string.vpn_error_nodes_blocked))
                    _vpnState.value = VpnState.DISCONNECTED
                    stopVpn()
                    return@launch
                }
                if (pfd != null && reconnectTarget != null) {
                    val onPaidNode = isPaidPlan
                    val reconnectFallbacks = if (reconnectNode != null) {
                        resolvePaidNodeFallbackCandidates(reconnectNode, reconnectTarget)
                    } else {
                        emptyList()
                    }
                    val tunnelAttempt = withTimeoutOrNull(if (onPaidNode) 90_000L else 60_000L) {
                        openWorkingTunnel(reconnectTarget, onPaidNode, pfd, emptyList(), reconnectFallbacks)
                    }
                    val active = tunnelAttempt?.first
                    if (active != null) {
                        if (isBelarusPlan) {
                            NodeEventStore.record(
                                this@MirageVpnService,
                                NodeEventStore.NODE_BELARUS,
                                NodeEventStore.STATE_UP,
                                null
                            )
                        }
                        _tunnelHealthy.value = true
                        _activeServer.value = active
                        _vpnState.value = VpnState.CONNECTED
                        if (active.pingMs in 1..9998) {
                            _activePing.value = active.pingMs
                        }
                        startSessionTimer(_sessionSeconds.value)
                        startSpeedMonitoring()
                        startPeriodicPing(active)

                        val minutes = _sessionSeconds.value / 60
                        val remSeconds = _sessionSeconds.value % 60
                        val durationStr = String.format("%02d:%02d", minutes, remSeconds)
                        val speed = _activeSpeed.value
                        notificationManager.updateConnected(
                            pingMs = _activePing.value,
                            durationStr = durationStr,
                            downBps = speed.downBps,
                            upBps = speed.upBps,
                            isSpeedEnabled = (settingsRepository.speedIntervalSeconds > 0)
                        )
                        AppLogger.i(TAG, "VPN успешно переподключен на узел: ${active.tag}")
                    } else {
                        if (isBelarusPlan) {
                            NodeEventStore.record(
                                this@MirageVpnService,
                                NodeEventStore.NODE_BELARUS,
                                NodeEventStore.STATE_DOWN,
                                "tunnel"
                            )
                        }
                        AppLogger.e(TAG, "Ни один узел не пропускает трафик при переподключении, полный перезапуск...")
                        stopVpn(cancelConnectionJob = false, stopService = false)
                        delay(300)
                        startVpn()
                    }
                } else {
                    stopVpn(cancelConnectionJob = false, stopService = false)
                    delay(300)
                    startVpn()
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Throwable) {
                AppLogger.e(TAG, "Ошибка при переподключении: ${e.message}", e)
                stopVpn(cancelConnectionJob = false, stopService = false)
                delay(300)
                startVpn()
            }
        }
    }

    companion object {
        private const val TAG = "MirageVpnService"
        private const val PRIVATE_DNS_WARNING_COOLDOWN_MS = 30 * 60 * 1000L

         
        private const val CORE_SETTLE_MS = 1_500L
         

        private val AI_APP_PACKAGES = listOf(
            "com.google.android.apps.bard",
            "com.google.android.googlequicksearchbox"
        )

        private const val TUN_MTU_WIFI = 1400
        private const val TUN_MTU_CELLULAR = 1380
        private const val WEAK_LINK_KBPS = 5000
        private const val WATCHDOG_INTERVAL_MS = 30_000L
        private const val WATCHDOG_PROBE_MS = 6000
        private const val WATCHDOG_MAX_FAILURES = 3
        private const val HANDOVER_DEBOUNCE_MS = 350L
        private const val MAX_DROP_RECOVERIES = 3
        private const val DROP_RECOVERY_BACKOFF_MS = 5_000L
        private const val MAX_DROP_RECOVERY_BACKOFF_MS = 30_000L



        private const val FRANCE_KEY_BUDGET_MS = 2_500L
    // Беларусь отвечает через панель H1Cloud: первый холодный запрос бывает
    // медленнее, поэтому даём больше времени, чем Франции.
    private const val BELARUS_KEY_BUDGET_MS = 8_000L
    private const val CACHED_KEY_BUDGET_MS = 1_200L
    private const val AUTO_DNS_TTL_MS = 10 * 60 * 1000L
    private const val AUTO_DNS_RETRY_MS = 3 * 60 * 1000L
    // Одной пробы достаточно: медиана по последним 5 замерам сглаживает
    // выбросы, а три параллельных TCP-соединения каждые 3 с зря жгли батарею.
    private const val PING_SAMPLES_PER_MEASUREMENT = 1
    private const val PING_HISTORY = 5
    private const val FIRST_PING_TIMEOUT_MS = 1_200
    private const val FIRST_PING_SAMPLES = 2
    private const val FIRST_PING_RETRY_MS = 1_000L
    private const val PING_TIMEOUT_MS = 2_000
    private const val MIN_PING_GAP_MS = 250L

        const val ACTION_CONNECT = "com.naua_security_mirage.app.ACTION_CONNECT"
        const val ACTION_DISCONNECT = "com.naua_security_mirage.app.ACTION_DISCONNECT"
        const val ACTION_RECONNECT = "com.naua_security_mirage.app.ACTION_RECONNECT"

        private val _vpnState = MutableStateFlow(VpnState.DISCONNECTED)
        val vpnState: StateFlow<VpnState> = _vpnState.asStateFlow()

        private val _activePing = MutableStateFlow(-1L)
        val activePing: StateFlow<Long> = _activePing.asStateFlow()

        private val _sessionSeconds = MutableStateFlow(0L)
        val sessionSeconds: StateFlow<Long> = _sessionSeconds.asStateFlow()

        private val _activeServer = MutableStateFlow<VlessServer?>(null)
        val activeServer: StateFlow<VlessServer?> = _activeServer.asStateFlow()

        private val _tunnelHealthy = MutableStateFlow(false)
        val tunnelHealthy: StateFlow<Boolean> = _tunnelHealthy.asStateFlow()

        private val _activeSpeed = MutableStateFlow(SpeedInfo())
        val activeSpeed: StateFlow<SpeedInfo> = _activeSpeed.asStateFlow()

        private var serviceInstance: MirageVpnService? = null

        /**
         * Быстрый замер задержки через активный прокси-туннель (via proxy GET),
         * аналогично механизму в Happ.
         */
        fun measureActiveTunnelLatency(timeoutMs: Int = 1000): Long {
            val service = serviceInstance ?: return -1L
            val rtt = service.xrayController?.measureTunnelRtt(timeoutMs) ?: -1L
            if (rtt in 1..9998) {
                _activePing.value = rtt
            }
            return rtt
        }

        fun protectSocket(socket: java.net.Socket): Boolean {
            val service = serviceInstance ?: return false
            return try {
                service.protect(socket)
            } catch (t: Throwable) {
                Log.w(TAG, "protect(socket) не удался: ${t.message}")
                false
            }
        }

        fun protectSocket(socket: java.net.DatagramSocket): Boolean = protectDatagram(socket)

        fun protectDatagram(socket: java.net.DatagramSocket): Boolean {
            val service = serviceInstance ?: return false
            return try {
                service.protect(socket)
            } catch (t: Throwable) {
                Log.w(TAG, "protect(datagramSocket) не удался: ${t.message}")
                false
            }
        }

        fun start(context: Context) {
            val intent = Intent(context, MirageVpnService::class.java).apply {
                action = ACTION_CONNECT
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            QuickTileCompat.requestVpnTileUpdate(context)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MirageVpnService::class.java).apply {
                action = ACTION_DISCONNECT
            }
            context.startService(intent)
            QuickTileCompat.requestVpnTileUpdate(context)
        }

        fun reconnect(context: Context) {
            val intent = Intent(context, MirageVpnService::class.java).apply {
                action = ACTION_RECONNECT
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            QuickTileCompat.requestVpnTileUpdate(context)
        }
    }
}
