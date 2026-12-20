package com.naua_security_mirage.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.net.VpnService
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.naua_security_mirage.app.BuildConfig
import com.naua_security_mirage.app.data.config.AppConfigRepository
import com.naua_security_mirage.app.data.model.DnsServer
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.model.VpnState
import com.naua_security_mirage.app.data.repository.DeviceIdRepository
import com.naua_security_mirage.app.data.repository.PingRepository
import com.naua_security_mirage.app.data.repository.SettingsRepository
import com.naua_security_mirage.app.data.repository.VlessKeyRepository
import com.naua_security_mirage.app.data.supabase.SupabaseManager
import com.naua_security_mirage.app.util.AppLogger
import com.naua_security_mirage.app.util.localizedForAppLanguage
import com.naua_security_mirage.app.vpn.MirageVpnService
import com.naua_security_mirage.shared.MirageActions
import com.naua_security_mirage.shared.MirageConstants
import com.naua_security_mirage.shared.MirageUiState
import com.naua_security_mirage.shared.ui.MirageUnifiedApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Unified 1-in-1 Compose UI entry point for Android, rendering the exact same
 * `MirageUnifiedApp` composables as the Windows Desktop client.
 */
class UnifiedMirageActivity : ComponentActivity() {

    private lateinit var settingsRepo: SettingsRepository
    private lateinit var deviceIdRepo: DeviceIdRepository
    private lateinit var keyRepo: VlessKeyRepository
    private lateinit var pingRepo: PingRepository

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            MirageVpnService.start(this)
        }
    }

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(newBase.localizedForAppLanguage())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        settingsRepo = SettingsRepository(this)
        deviceIdRepo = DeviceIdRepository(this)
        keyRepo = VlessKeyRepository(this, deviceIdRepo)
        pingRepo = PingRepository()
        AppLogger.init(this)
        AppConfigRepository.init(this)
        SupabaseManager.instance.init(this)

        handleIncomingIntent(intent)

        setContent {
            val scope = rememberCoroutineScope()
            val vpnState by MirageVpnService.vpnState.collectAsState()
            val activeServer by MirageVpnService.activeServer.collectAsState()
            val activePing by MirageVpnService.activePing.collectAsState()
            val sessionSeconds by MirageVpnService.sessionSeconds.collectAsState()
            val activeSpeed by MirageVpnService.activeSpeed.collectAsState()
            val currentUser by SupabaseManager.instance.currentUser.collectAsState()
            val subscription by SupabaseManager.instance.subscription.collectAsState()
            val appConfig by AppConfigRepository.config.collectAsState()

            var selectedPlan by remember { mutableStateOf(settingsRepo.selectedServerPlan) }
            var selectedProtocol by remember { mutableStateOf(settingsRepo.getProtocolForNode(selectedPlan)) }
            var preferredFreeNodeKey by remember { mutableStateOf(settingsRepo.preferredFreeNodeKey) }
            var freeServers by remember { mutableStateOf<List<VlessServer>>(emptyList()) }
            var isRefreshing by remember { mutableStateOf(false) }
            var statusNotice by remember { mutableStateOf<String?>(null) }
            var settingsRevision by remember { mutableIntStateOf(0) }
            var logsRevision by remember { mutableIntStateOf(0) }

            LaunchedEffect(Unit) {
                scope.launch {
                    val fetched = withContext(Dispatchers.IO) {
                        runCatching { keyRepo.getVlessServers(false) }.getOrDefault(emptyList())
                    }
                    if (fetched.isNotEmpty()) {
                        freeServers = withContext(Dispatchers.IO) {
                            runCatching { pingRepo.measureAllPings(fetched) }.getOrDefault(fetched)
                        }
                    }
                }
            }

            val paidUntilRaw = subscription?.paidUntil
            val daysLeft = remember(paidUntilRaw) { computeDaysLeft(paidUntilRaw) }
            val isSubActive = remember(subscription) { SupabaseManager.instance.hasActiveSubscription() }

            val uiState = remember(
                vpnState,
                activeServer,
                activePing,
                sessionSeconds,
                activeSpeed,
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
                    activePingMs = activePing,
                    downloadSpeed = formatRate(activeSpeed.downBps),
                    uploadSpeed = formatRate(activeSpeed.upBps),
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
                    versionLabel = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    platformName = "Mirage",
                    statusNotice = statusNotice,
                    isDesktopWindowChrome = false,
                    showHysteria2Option = true
                )
            }

            val actions = remember(selectedPlan, vpnState) {
                MirageActions(
                    onToggleConnect = {
                        if (vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING) {
                            MirageVpnService.stop(this@UnifiedMirageActivity)
                        } else {
                            val prep = VpnService.prepare(this@UnifiedMirageActivity)
                            if (prep != null) {
                                vpnPermissionLauncher.launch(prep)
                            } else {
                                MirageVpnService.start(this@UnifiedMirageActivity)
                            }
                        }
                    },
                    onRefresh = {
                        scope.launch {
                            isRefreshing = true
                            try {
                                withContext(Dispatchers.IO) {
                                    AppConfigRepository.refresh(force = true)
                                    val fetched = keyRepo.getVlessServers(forceRefresh = true)
                                    freeServers = if (fetched.isEmpty()) {
                                        emptyList()
                                    } else {
                                        pingRepo.measureAllPings(fetched)
                                    }
                                }
                                logsRevision++
                            } finally {
                                isRefreshing = false
                            }
                        }
                    },
                    onToggleLanguage = {
                        val next = if (settingsRepo.appLanguage == SettingsRepository.LANG_RU) {
                            SettingsRepository.LANG_EN
                        } else {
                            SettingsRepository.LANG_RU
                        }
                        settingsRepo.appLanguage = next
                        settingsRevision++
                    },
                    onSelectPlan = { plan ->
                        val before = selectedPlan
                        selectedPlan = plan
                        settingsRepo.selectedServerPlan = plan
                        if (settingsRepo.isPaidPlan(plan)) settingsRepo.lastPaidPlan = plan
                        selectedProtocol = settingsRepo.getProtocolForNode(plan)
                        if (before != plan && (vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING)) {
                            MirageVpnService.reconnect(this@UnifiedMirageActivity)
                        }
                    },
                    onSelectFreeNode = { key ->
                        preferredFreeNodeKey = key
                        settingsRepo.preferredFreeNodeKey = key
                        if ((vpnState == VpnState.CONNECTED || vpnState == VpnState.CONNECTING) &&
                            !settingsRepo.isPaidPlan(selectedPlan)
                        ) {
                            MirageVpnService.reconnect(this@UnifiedMirageActivity)
                        }
                    },
                    onSelectProtocol = { proto ->
                        selectedProtocol = proto
                        settingsRepo.setProtocolForNode(selectedPlan, proto)
                        if (vpnState == VpnState.CONNECTED && settingsRepo.isPaidPlan(selectedPlan)) {
                            MirageVpnService.reconnect(this@UnifiedMirageActivity)
                        }
                    },
                    onOpenFreePicker = {
                        scope.launch {
                            val measured = withContext(Dispatchers.IO) {
                                val fetched = keyRepo.getVlessServers(false)
                                if (fetched.isEmpty()) emptyList() else pingRepo.measureAllPings(fetched)
                            }
                            if (measured.isNotEmpty()) freeServers = measured
                        }
                    },
                    onSignInGoogle = {
                        scope.launch {
                            val user = SupabaseManager.instance.signInWithGoogle(this@UnifiedMirageActivity)
                            if (user == null) {
                                statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) {
                                    "Sign-in cancelled or failed"
                                } else {
                                    "Вход отменён или не выполнен"
                                }
                            }
                        }
                    },
                    onSignInTelegram = { openExternalUrl(MirageConstants.TELEGRAM_BOT_URL) },
                    onSignOut = {
                        SupabaseManager.instance.signOut()
                        settingsRevision++
                    },
                    onRefreshSubscription = {
                        scope.launch {
                            SupabaseManager.instance.refreshSubscription()
                            statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) {
                                "Subscription updated"
                            } else {
                                "Подписка обновлена"
                            }
                        }
                    },
                    onOpenPlanPayment = { openExternalUrl(MirageConstants.TELEGRAM_BOT_URL) },
                    onOpenBotUrl = { openExternalUrl(MirageConstants.TELEGRAM_BOT_URL) },
                    onExportConfig = {
                        scope.launch {
                            val links = if (settingsRepo.isPaidPlan(selectedPlan)) {
                                if (selectedPlan == SettingsRepository.PLAN_PREMIUM_BELARUS) {
                                    SupabaseManager.instance.getBelarusLinks()
                                } else {
                                    SupabaseManager.instance.getFranceLinks()
                                }
                            } else {
                                freeServers.map { it.toShareUri() }
                            }
                            val text = links.joinToString("\n").trim()
                            if (text.isNotEmpty()) {
                                copyText("Mirage Config", text)
                                statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) {
                                    "Config copied"
                                } else {
                                    "Ключ скопирован"
                                }
                            } else {
                                statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) {
                                    "No config available yet"
                                } else {
                                    "Ключ пока не получен"
                                }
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
                        settingsRepo.isAutoStartOnBootEnabled = enabled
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
                        settingsRepo.selectedDnsId = if (url.isNotBlank()) DnsServer.CUSTOM_ID else DnsServer.DEFAULT_ID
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
                        copyText("Mirage Logs", AppLogger.getAllLogsFormatted())
                        statusNotice = if (settingsRepo.appLanguage == SettingsRepository.LANG_EN) {
                            "Logs copied"
                        } else {
                            "Логи скопированы"
                        }
                    },
                    onResetAppearance = {
                        settingsRepo.resetAppearanceToDefaults()
                        settingsRevision++
                    },
                    onDismissNotice = { statusNotice = null }
                )
            }

            MirageUnifiedApp(state = uiState, actions = actions)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme == "mirage" && data.host == "auth" && data.path == "/callback") {
            lifecycleScope.launch {
                SupabaseManager.instance.handleOAuthCallback(data)
            }
        } else if (data.scheme == "mirage" && data.host == "payment") {
            lifecycleScope.launch {
                SupabaseManager.instance.refreshSubscription()
            }
        }
    }

    private fun copyText(label: String, text: String) {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    private fun openExternalUrl(url: String) {
        runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    private fun formatRate(bps: Long): String {
        return when {
            bps >= 1_048_576L -> String.format(Locale.US, "%.1f MB/s", bps / 1_048_576.0)
            bps >= 1_024L -> String.format(Locale.US, "%.0f KB/s", bps / 1_024.0)
            else -> "$bps B/s"
        }
    }

    private fun computeDaysLeft(rawIso: String?): Int {
        if (rawIso.isNullOrBlank()) return 0
        return runCatching {
            val cleaned = rawIso.replace(Regex("\\.\\d+"), "")
            val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val target = fmt.parse(cleaned)?.time ?: return 0
            val diff = target - System.currentTimeMillis()
            if (diff <= 0L) 0 else kotlin.math.ceil(diff / 86_400_000.0).toInt()
        }.getOrDefault(0)
    }
}
