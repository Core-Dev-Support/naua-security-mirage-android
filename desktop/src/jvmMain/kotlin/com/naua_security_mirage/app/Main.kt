package com.naua_security_mirage.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Tray
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.naua_security_mirage.app.core.VpnCoreService
import com.naua_security_mirage.app.data.SessionJournal
import com.naua_security_mirage.app.data.config.AppConfigRepository
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.model.VpnState
import com.naua_security_mirage.app.data.repository.DeviceIdRepository
import com.naua_security_mirage.app.data.repository.FreeNodeHelper
import com.naua_security_mirage.app.data.repository.GeoRoutingRepository
import com.naua_security_mirage.app.data.repository.PingRepository
import com.naua_security_mirage.app.data.repository.SettingsRepository
import com.naua_security_mirage.app.data.repository.VlessKeyRepository
import com.naua_security_mirage.app.data.supabase.SupabaseConfig
import com.naua_security_mirage.app.data.supabase.SupabaseManager
import com.naua_security_mirage.app.ui.screens.AppsScreen
import com.naua_security_mirage.app.ui.theme.MirageTheme
import com.naua_security_mirage.app.util.AppLogger
import com.naua_security_mirage.shared.MirageActions
import com.naua_security_mirage.shared.MirageConstants
import com.naua_security_mirage.shared.MirageUiState
import com.naua_security_mirage.shared.ui.MirageUnifiedApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.awt.Desktop
import java.awt.Dimension
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption
import java.time.Instant
import java.time.temporal.ChronoUnit
import javax.swing.SwingUtilities
import kotlin.system.exitProcess

fun main(args: Array<String>) {
    try {
        Socket("localhost", 45678).use { s ->
            val arg = args.firstOrNull() ?: "show"
            val writer = java.io.PrintWriter(s.getOutputStream(), true)
            writer.println(arg)
        }
        exitProcess(0)
    } catch (_: Exception) {
    }

    application {
        val instanceLock = remember {
            try {
                val f = File(System.getProperty("user.home"), ".naua-mirage.lock")
                val ch = FileChannel.open(f.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE)
                ch.tryLock()
            } catch (_: Exception) {
                null
            }
        }
        if (instanceLock == null) {
            LaunchedEffect(Unit) { exitApplication() }
            return@application
        }

        val settingsRepo = remember { SettingsRepository() }
        val deviceIdRepo = remember { DeviceIdRepository() }
        val keyRepo = remember { VlessKeyRepository(deviceIdRepo) }
        val pingRepo = remember { PingRepository() }
        val geoRepo = remember { GeoRoutingRepository(settingsRepo) }
        val vpnCore = remember { VpnCoreService(settingsRepo, geoRepo) }
        val scope = rememberCoroutineScope()

        var selectedPlan by remember { mutableStateOf(settingsRepo.selectedServerPlan) }
        var selectedProtocol by remember { mutableStateOf(settingsRepo.getProtocolForNode(selectedPlan)) }
        var preferredFreeNodeKey by remember { mutableStateOf(settingsRepo.preferredFreeNodeKey) }
        var freeServers by remember { mutableStateOf<List<VlessServer>>(emptyList()) }
        var activeServer by remember { mutableStateOf<VlessServer?>(null) }
        var isRefreshing by remember { mutableStateOf(false) }
        var isVisible by remember { mutableStateOf(true) }
        var showAppsOverlay by remember { mutableStateOf(false) }
        var statusNotice by remember { mutableStateOf<String?>(null) }
        var sessionSeconds by remember { mutableStateOf(0L) }
        var logsRevision by remember { mutableStateOf(0) }
        var settingsRevision by remember { mutableStateOf(0) }

        val vpnState by vpnCore.vpnState.collectAsState()
        val downloadSpeed by vpnCore.downloadSpeed.collectAsState()
        val uploadSpeed by vpnCore.uploadSpeed.collectAsState()
        val currentUser by SupabaseManager.instance.currentUser.collectAsState()
        val subscription by SupabaseManager.instance.subscription.collectAsState()
        val appConfig by AppConfigRepository.config.collectAsState()

        val serverSocket = remember { try { ServerSocket(45678) } catch (_: Exception) { null } }
        LaunchedEffect(serverSocket) {
            serverSocket?.let { ss ->
                withContext(Dispatchers.IO) {
                    while (isActive) {
                        try {
                            val client = ss.accept()
                            val line = client.getInputStream().bufferedReader().readLine()?.trim()?.removeSurrounding("\"")
                            if (!line.isNullOrBlank() && (line.startsWith("mirage://") || line.contains("access_token="))) {
                                SupabaseManager.instance.handleAuthCallbackUrl(line)
                            }
                            SwingUtilities.invokeLater { isVisible = true }
                            client.close()
                        } catch (_: Exception) {
                        }
                    }
                }
            }
        }

        suspend fun resolvePaidServer(planId: String): VlessServer? {
            val paidNode = AppConfigRepository.node(planId)
                ?: AppConfigRepository.node(settingsRepo.lastPaidPlan)
                ?: appConfig.paidNodes.firstOrNull()
            val key = if (paidNode != null) SupabaseManager.instance.ensurePaidNodeKey(paidNode) else null
            if (!key.isNullOrBlank()) {
                return VlessServer.fromUri(key, paidNode?.label(settingsRepo.appLanguage == SettingsRepository.LANG_EN))
            }
            if (SupabaseConfig.FRANCE_HOST.isBlank()) return null
            val user = SupabaseManager.instance.currentUser.value
            return VlessServer(
                id = "france-premium",
                tag = paidNode?.label(settingsRepo.appLanguage == SettingsRepository.LANG_EN) ?: "Netherlands",
                address = SupabaseConfig.FRANCE_HOST,
                port = SupabaseConfig.FRANCE_PORT,
                uuid = user?.id ?: SupabaseConfig.FRANCE_DEFAULT_UUID,
                network = "tcp",
                security = "reality",
                publicKey = SupabaseConfig.FRANCE_PBK,
                fingerprint = SupabaseConfig.FRANCE_FINGERPRINT,
                serverName = SupabaseConfig.FRANCE_SNI,
                host = SupabaseConfig.FRANCE_SNI,
                mode = "none",
                path = SupabaseConfig.FRANCE_SPX,
                shortId = SupabaseConfig.FRANCE_SID,
                flow = "xtls-rprx-vision"
            )
        }

        suspend fun pickFreeServer(list: List<VlessServer>): VlessServer? {
            if (list.isEmpty()) return null
            val pinned = preferredFreeNodeKey?.takeIf { it.isNotBlank() }?.let { wanted ->
                list.firstOrNull { FreeNodeHelper.freeNodeKey(it) == wanted }
            }
            return pinned ?: pingRepo.selectBestServer(list) ?: list.firstOrNull()
        }

        suspend fun connectCurrentPlan() {
            if (settingsRepo.isPaidPlan(selectedPlan)) {
                val target = resolvePaidServer(selectedPlan)
                if (target != null) {
                    activeServer = target
                    vpnCore.start(target)
                } else {
                    statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) {
                        "Unable to fetch paid node key. Sign in or check your subscription."
                    } else {
                        "Не удалось получить ключ платного узла. Войдите или проверьте подписку."
                    }
                }
            } else {
                var list = freeServers
                if (list.isEmpty()) {
                    val fetched = keyRepo.getVlessServers()
                    val measured = pingRepo.measureAllPings(fetched)
                    freeServers = measured
                    list = measured
                }
                val target = pickFreeServer(list)
                if (target != null) {
                    activeServer = target
                    vpnCore.start(target)
                } else {
                    statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) {
                        "No free servers available right now."
                    } else {
                        "Бесплатные серверы сейчас недоступны."
                    }
                }
            }
        }

        var previousVpnState by remember { mutableStateOf(vpnState) }
        LaunchedEffect(vpnState) {
            if (previousVpnState == VpnState.CONNECTED && vpnState != VpnState.CONNECTED) {
                if (sessionSeconds > 1) {
                    val tag = activeServer?.tag ?: "Mirage"
                    SessionJournal.add(tag, sessionSeconds)
                }
            }
            previousVpnState = vpnState
            if (vpnState == VpnState.CONNECTED) {
                sessionSeconds = 0L
                while (isActive) {
                    delay(1000)
                    sessionSeconds++
                }
            } else {
                sessionSeconds = 0L
            }
        }

        LaunchedEffect(Unit) {
            AppLogger.init(settingsRepo)
            geoRepo.initFromBundledIfNeeded()
            AppConfigRepository.init(settingsRepo)

            val initialArg = args.firstOrNull()?.trim()?.removeSurrounding("\"")
            if (!initialArg.isNullOrBlank() && (initialArg.startsWith("mirage://") || initialArg.contains("access_token="))) {
                SupabaseManager.instance.handleAuthCallbackUrl(initialArg)
            }

            scope.launch {
                try {
                    val fetched = keyRepo.getVlessServers()
                    freeServers = fetched
                    val measured = pingRepo.measureAllPings(fetched)
                    freeServers = measured
                    if (!settingsRepo.isPaidPlan(selectedPlan)) {
                        activeServer = pickFreeServer(measured)
                    }
                } catch (e: Exception) {
                    AppLogger.e("Main", "Ошибка загрузки серверов: ${e.message}")
                }
            }
        }

        // Compact vertical window matching the Android phone layout 1:1.
        val windowState = rememberWindowState(
            position = WindowPosition(Alignment.Center),
            size = DpSize(420.dp, 780.dp)
        )
        val appIcon = painterResource("icon.png")

        Tray(
            icon = appIcon,
            tooltip = "NAUA Security Mirage PC",
            onAction = { isVisible = true },
            menu = {
                Item("Открыть", onClick = { isVisible = true })
                Separator()
                Item(
                    if (vpnState == VpnState.CONNECTED) "Отключить VPN" else "Подключить VPN",
                    onClick = {
                        scope.launch {
                            if (vpnState == VpnState.CONNECTED) vpnCore.stop() else connectCurrentPlan()
                        }
                    }
                )
                Separator()
                Item("Выход", onClick = {
                    scope.launch {
                        vpnCore.stop()
                        exitApplication()
                    }
                })
            }
        )

        fun copyToClipboard(text: String) {
            runCatching {
                Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
            }
        }

        fun openUrl(url: String) {
            runCatching {
                if (Desktop.isDesktopSupported()) Desktop.getDesktop().browse(URI(url))
            }
        }

        val paidUntilRaw = subscription?.paidUntil
        val daysLeft = remember(paidUntilRaw) {
            runCatching {
                if (paidUntilRaw.isNullOrBlank()) 0
                else ChronoUnit.DAYS.between(Instant.now(), Instant.parse(paidUntilRaw)).toInt().coerceAtLeast(0)
            }.getOrDefault(0)
        }
        val isSubActive = remember(subscription) { SupabaseManager.instance.hasActiveSubscription() }

        val uiState = remember(
            vpnState,
            activeServer,
            downloadSpeed,
            uploadSpeed,
            sessionSeconds,
            isRefreshing,
            selectedPlan,
            selectedProtocol,
            freeServers,
            preferredFreeNodeKey,
            appConfig,
            currentUser,
            subscription,
            isSubActive,
            daysLeft,
            settingsRevision,
            logsRevision,
            statusNotice
        ) {
            MirageUiState(
                vpnState = vpnState,
                activeServerTag = activeServer?.tag.orEmpty(),
                activePingMs = activeServer?.pingMs ?: -1L,
                downloadSpeed = downloadSpeed,
                uploadSpeed = uploadSpeed,
                sessionSeconds = sessionSeconds,
                isRefreshing = isRefreshing,
                isEnglish = settingsRepo.appLanguage == SettingsRepository.LANG_EN,
                selectedPlanId = selectedPlan,
                selectedProtocol = selectedProtocol,
                paidNodes = appConfig.paidNodes,
                freeNodes = freeServers,
                preferredFreeNodeKey = preferredFreeNodeKey,
                subscriptionPlans = appConfig.plans,
                isSignedIn = currentUser != null,
                userEmail = currentUser?.email,
                isEmailMasked = settingsRepo.isEmailMasked,
                isSubscriptionActive = isSubActive,
                subscriptionDaysLeft = daysLeft,
                subscriptionPaidUntil = paidUntilRaw,
                themePreset = settingsRepo.themePreset,
                accentColorArgb = if (settingsRepo.customConnectBtnColor != 0) {
                    settingsRepo.customConnectBtnColor.toLong() and 0xFFFFFFFFL
                } else {
                    0xFFE8A33DL
                },
                areAnimationsEnabled = settingsRepo.areAnimationsEnabled,
                isDirectRuEnabled = settingsRepo.isDirectRuEnabled,
                isKillSwitchEnabled = settingsRepo.isKillSwitchEnabled,
                isAutoStartEnabled = settingsRepo.isAutoStartOnBootEnabled,
                selectedDnsId = settingsRepo.selectedDnsId,
                customDnsUrl = settingsRepo.customDnsUrl,
                customWebsites = settingsRepo.getCustomWebsites(),
                logsText = AppLogger.getAllLogsFormatted(),
                versionLabel = "${MirageConstants.APP_VERSION_NAME} (${MirageConstants.APP_VERSION_CODE})",
                platformName = "Mirage PC",
                statusNotice = statusNotice,
                isDesktopWindowChrome = true,
                showHysteria2Option = false
            )
        }

        val actions = remember(selectedPlan, freeServers, vpnState) {
            MirageActions(
                onToggleConnect = {
                    scope.launch {
                        if (vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING) {
                            vpnCore.stop()
                        } else {
                            connectCurrentPlan()
                        }
                    }
                },
                onRefresh = {
                    scope.launch {
                        isRefreshing = true
                        try {
                            AppConfigRepository.refresh(force = true)
                            val fetched = keyRepo.getVlessServers(forceRefresh = true)
                            val measured = pingRepo.measureAllPings(fetched)
                            freeServers = measured
                            if (!settingsRepo.isPaidPlan(selectedPlan)) {
                                activeServer = pickFreeServer(measured)
                            }
                            logsRevision++
                        } finally {
                            isRefreshing = false
                        }
                    }
                },
                onToggleLanguage = {
                    settingsRepo.appLanguage = if (settingsRepo.appLanguage == SettingsRepository.LANG_RU) {
                        SettingsRepository.LANG_EN
                    } else {
                        SettingsRepository.LANG_RU
                    }
                    settingsRevision++
                },
                onSelectPlan = { plan ->
                    val before = selectedPlan
                    selectedPlan = plan
                    settingsRepo.selectedServerPlan = plan
                    if (settingsRepo.isPaidPlan(plan)) settingsRepo.lastPaidPlan = plan
                    selectedProtocol = settingsRepo.getProtocolForNode(plan)
                    if (before != plan && (vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING)) {
                        scope.launch {
                            vpnCore.stop()
                            delay(350)
                            connectCurrentPlan()
                        }
                    } else if (!settingsRepo.isPaidPlan(plan)) {
                        scope.launch { activeServer = pickFreeServer(freeServers) }
                    }
                },
                onSelectFreeNode = { key ->
                    preferredFreeNodeKey = key
                    settingsRepo.preferredFreeNodeKey = key
                    scope.launch {
                        activeServer = pickFreeServer(freeServers)
                        if (vpnState == VpnState.CONNECTED && !settingsRepo.isPaidPlan(selectedPlan)) {
                            vpnCore.stop()
                            delay(300)
                            connectCurrentPlan()
                        }
                    }
                },
                onSelectProtocol = { proto ->
                    selectedProtocol = proto
                    settingsRepo.setProtocolForNode(selectedPlan, proto)
                },
                onOpenFreePicker = {
                    scope.launch {
                        val fetched = keyRepo.getVlessServers(forceRefresh = false)
                        if (fetched.isNotEmpty()) {
                            freeServers = pingRepo.measureAllPings(fetched)
                        }
                    }
                },
                onSignInGoogle = {
                    scope.launch {
                        val res = SupabaseManager.instance.signInWithGoogle()
                        if (res.isFailure) statusNotice = res.exceptionOrNull()?.message
                    }
                },
                onSignInTelegram = { openUrl(MirageConstants.TELEGRAM_BOT_URL) },
                onSignOut = {
                    scope.launch {
                        SupabaseManager.instance.signOut()
                        settingsRevision++
                    }
                },
                onRefreshSubscription = {
                    scope.launch {
                        SupabaseManager.instance.refreshSubscription()
                        statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) "Subscription updated" else "Подписка обновлена"
                    }
                },
                onOpenPlanPayment = { openUrl(MirageConstants.TELEGRAM_BOT_URL) },
                onOpenBotUrl = { openUrl(MirageConstants.TELEGRAM_BOT_URL) },
                onExportConfig = {
                    scope.launch {
                        val server = if (settingsRepo.isPaidPlan(selectedPlan)) {
                            resolvePaidServer(selectedPlan)
                        } else {
                            pickFreeServer(freeServers)
                        }
                        if (server != null) {
                            copyToClipboard(server.toShareUri())
                            statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) "Config copied" else "Ключ скопирован"
                        }
                    }
                },
                onSelectTheme = { preset ->
                    settingsRepo.themePreset = preset
                    settingsRevision++
                },
                onSelectAccentColor = { argb ->
                    settingsRepo.customConnectBtnColor = argb.toInt()
                    settingsRevision++
                },
                onToggleAnimations = { enabled ->
                    settingsRepo.areAnimationsEnabled = enabled
                    settingsRevision++
                },
                onToggleDirectRu = { enabled ->
                    settingsRepo.isDirectRuEnabled = enabled
                    settingsRevision++
                },
                onToggleKillSwitch = { enabled ->
                    settingsRepo.isKillSwitchEnabled = enabled
                    settingsRevision++
                },
                onToggleAutoStart = { enabled ->
                    settingsRepo.setAutoStartOnBoot(enabled)
                    settingsRevision++
                },
                onToggleMaskEmail = { enabled ->
                    settingsRepo.isEmailMasked = enabled
                    settingsRevision++
                },
                onSelectDns = { id ->
                    settingsRepo.selectedDnsId = id
                    settingsRevision++
                },
                onSaveCustomDns = { url ->
                    settingsRepo.customDnsUrl = url
                    settingsRepo.selectedDnsId = if (url.isNotBlank()) "custom" else "cloudflare"
                    settingsRevision++
                },
                onAddWebsite = { domain ->
                    settingsRepo.addCustomWebsite(domain)
                    settingsRevision++
                },
                onToggleWebsite = { domain, enabled ->
                    settingsRepo.setCustomWebsiteEnabled(domain, enabled)
                    settingsRevision++
                },
                onRemoveWebsite = { domain ->
                    settingsRepo.removeCustomWebsite(domain)
                    settingsRevision++
                },
                onClearLogs = {
                    AppLogger.clear()
                    logsRevision++
                },
                onCopyLogs = {
                    copyToClipboard(AppLogger.getAllLogsFormatted())
                    statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) "Logs copied" else "Логи скопированы"
                },
                onResetAppearance = {
                    settingsRepo.resetAppearanceToDefaults()
                    settingsRevision++
                },
                onDismissNotice = { statusNotice = null },
                onOpenAppsScreen = { showAppsOverlay = true }
            )
        }

        Window(
            onCloseRequest = {
                if (settingsRepo.isStatusNotificationEnabled) {
                    isVisible = false
                } else {
                    scope.launch {
                        vpnCore.stop()
                        exitApplication()
                    }
                }
            },
            state = windowState,
            visible = isVisible,
            title = "Mirage — NAUA Security",
            icon = appIcon,
            undecorated = false,
            resizable = true
        ) {
            window.minimumSize = Dimension(380, 680)
            if (showAppsOverlay) {
                MirageTheme(settingsRepository = settingsRepo) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        AppsScreen(
                            settingsRepository = settingsRepo,
                            onBack = { showAppsOverlay = false }
                        )
                    }
                }
            } else {
                MirageUnifiedApp(state = uiState, actions = actions)
            }
        }
    }
}
