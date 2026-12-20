package com.naua_security_mirage.shared

import com.naua_security_mirage.app.data.config.PaidNode
import com.naua_security_mirage.app.data.config.SubscriptionPlan
import com.naua_security_mirage.app.data.model.CustomWebsite
import com.naua_security_mirage.app.data.model.DnsServer
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.model.VpnState
import kotlinx.coroutines.flow.StateFlow

/**
 * Shared contract between the unified 1-in-1 Compose UI (`shared-ui`) and
 * platform implementations (Android `MirageVpnService` / Windows `VpnCoreService`).
 */
interface VpnController {
    val state: StateFlow<VpnState>
    val currentServer: StateFlow<VlessServer?>
    val downloadSpeed: StateFlow<String>
    val uploadSpeed: StateFlow<String>
    suspend fun connect(server: VlessServer): Boolean
    suspend fun disconnect()
}

enum class MirageScreen {
    HOME,
    SETTINGS,
    APPEARANCE,
    DNS,
    WEBSITES,
    LOGS
}

object MirageConstants {
    const val PLAN_FREE = "free"
    const val THEME_DARK = "dark"
    const val THEME_NEW_YEAR = "new_year"
    const val PROTOCOL_AUTO = "auto"
    const val PROTOCOL_XHTTP = "xhttp"
    const val PROTOCOL_HYSTERIA2 = "hysteria2"
    const val LANG_RU = "ru"
    const val LANG_EN = "en"
    const val APP_VERSION_NAME = "1.4.3"
    const val APP_VERSION_CODE = 9
    const val TELEGRAM_BOT_URL = "https://t.me/NAUA_Security_Mirage_Bot"
}

data class MirageUiState(
    val vpnState: VpnState = VpnState.DISCONNECTED,
    val activeServerTag: String = "",
    val activePingMs: Long = -1L,
    val downloadSpeed: String = "0 B/s",
    val uploadSpeed: String = "0 B/s",
    val sessionSeconds: Long = 0L,
    val isRefreshing: Boolean = false,
    val hasUpdate: Boolean = false,
    val updateVersion: String? = null,
    val isEnglish: Boolean = false,
    val selectedPlanId: String = MirageConstants.PLAN_FREE,
    val selectedProtocol: String = MirageConstants.PROTOCOL_AUTO,
    val paidNodes: List<PaidNode> = emptyList(),
    val freeNodes: List<VlessServer> = emptyList(),
    val preferredFreeNodeKey: String? = null,
    val subscriptionPlans: List<SubscriptionPlan> = emptyList(),
    val isSignedIn: Boolean = false,
    val userEmail: String? = null,
    val isEmailMasked: Boolean = false,
    val isSubscriptionActive: Boolean = false,
    val subscriptionDaysLeft: Int = 0,
    val subscriptionPaidUntil: String? = null,
    val themePreset: String = MirageConstants.THEME_DARK,
    val accentColorArgb: Long = 0xFFE8A33D,
    val areAnimationsEnabled: Boolean = true,
    val isDirectRuEnabled: Boolean = true,
    val isKillSwitchEnabled: Boolean = true,
    val isAutoStartEnabled: Boolean = false,
    val selectedDnsId: String = DnsServer.DEFAULT_ID,
    val customDnsUrl: String = "",
    val customWebsites: List<CustomWebsite> = emptyList(),
    val logsText: String = "",
    val versionLabel: String = "${MirageConstants.APP_VERSION_NAME} (${MirageConstants.APP_VERSION_CODE})",
    val platformName: String = "Mirage",
    val statusNotice: String? = null,
    val isDesktopWindowChrome: Boolean = false,
    val showHysteria2Option: Boolean = true
)

data class MirageActions(
    val onToggleConnect: () -> Unit,
    val onRefresh: () -> Unit,
    val onToggleLanguage: () -> Unit,
    val onSelectPlan: (String) -> Unit,
    val onSelectFreeNode: (String?) -> Unit,
    val onSelectProtocol: (String) -> Unit,
    val onOpenFreePicker: () -> Unit = {},
    val onSignInGoogle: () -> Unit = {},
    val onSignInTelegram: () -> Unit = {},
    val onSignOut: () -> Unit = {},
    val onRefreshSubscription: () -> Unit = {},
    val onOpenPlanPayment: (SubscriptionPlan) -> Unit = {},
    val onOpenBotUrl: () -> Unit = {},
    val onOpenUpdate: () -> Unit = {},
    val onExportConfig: () -> Unit = {},
    val onSelectTheme: (String) -> Unit = {},
    val onSelectAccentColor: (Long) -> Unit = {},
    val onToggleAnimations: (Boolean) -> Unit = {},
    val onToggleDirectRu: (Boolean) -> Unit = {},
    val onToggleKillSwitch: (Boolean) -> Unit = {},
    val onToggleAutoStart: (Boolean) -> Unit = {},
    val onToggleMaskEmail: (Boolean) -> Unit = {},
    val onSelectDns: (String) -> Unit = {},
    val onSaveCustomDns: (String) -> Unit = {},
    val onAddWebsite: (String) -> Unit = {},
    val onToggleWebsite: (String, Boolean) -> Unit = { _, _ -> },
    val onRemoveWebsite: (String) -> Unit = {},
    val onClearLogs: () -> Unit = {},
    val onCopyLogs: () -> Unit = {},
    val onResetAppearance: () -> Unit = {},
    val onDismissNotice: () -> Unit = {},
    val onOpenAppsScreen: (() -> Unit)? = null
)
