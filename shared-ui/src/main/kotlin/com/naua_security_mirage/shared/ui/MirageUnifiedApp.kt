package com.naua_security_mirage.shared.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.AlertDialog
import androidx.compose.material.Icon
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naua_security_mirage.app.data.model.DnsServer
import com.naua_security_mirage.app.data.model.VpnState
import com.naua_security_mirage.shared.MirageActions
import com.naua_security_mirage.shared.MirageConstants
import com.naua_security_mirage.shared.MirageScreen
import com.naua_security_mirage.shared.MirageUiState

/**
 * Single 1-in-1 cross-platform UI rendered identically on both Android and
 * Windows Desktop (compact vertical window ~420x780).
 *
 * Uses strictly platform-agnostic `androidx.compose.*` APIs.
 */
@Composable
fun MirageUnifiedApp(
    state: MirageUiState,
    actions: MirageActions
) {
    MirageUnifiedTheme(
        themePreset = state.themePreset,
        accentColorArgb = state.accentColorArgb
    ) {
        val palette = LocalMiragePalette.current
        var screen by remember { mutableStateOf(MirageScreen.HOME) }
        var showAuthDialog by remember { mutableStateOf(false) }
        var showPlansDialog by remember { mutableStateOf(false) }

        MirageBackdrop(
            palette = palette,
            animationsEnabled = state.areAnimationsEnabled
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Crossfade(targetState = screen, modifier = Modifier.weight(1f)) { current ->
                    when (current) {
                        MirageScreen.HOME -> MirageHomeScreen(
                            state = state,
                            actions = actions,
                            onOpenSettings = { screen = MirageScreen.SETTINGS },
                            onOpenAuth = { showAuthDialog = true },
                            onOpenPlans = { showPlansDialog = true }
                        )
                        MirageScreen.SETTINGS -> MirageSettingsScreen(
                            state = state,
                            actions = actions,
                            onBack = { screen = MirageScreen.HOME },
                            onOpenAppearance = { screen = MirageScreen.APPEARANCE },
                            onOpenDns = { screen = MirageScreen.DNS },
                            onOpenWebsites = { screen = MirageScreen.WEBSITES },
                            onOpenLogs = { screen = MirageScreen.LOGS },
                            onOpenAuth = { showAuthDialog = true },
                            onOpenPlans = { showPlansDialog = true }
                        )
                        MirageScreen.APPEARANCE -> MirageAppearanceScreen(
                            state = state,
                            actions = actions,
                            onBack = { screen = MirageScreen.SETTINGS }
                        )
                        MirageScreen.DNS -> MirageDnsScreen(
                            state = state,
                            actions = actions,
                            onBack = { screen = MirageScreen.SETTINGS }
                        )
                        MirageScreen.WEBSITES -> MirageWebsitesScreen(
                            state = state,
                            actions = actions,
                            onBack = { screen = MirageScreen.SETTINGS }
                        )
                        MirageScreen.LOGS -> MirageLogsScreen(
                            state = state,
                            actions = actions,
                            onBack = { screen = MirageScreen.SETTINGS }
                        )
                    }
                }

                AnimatedVisibility(visible = !state.statusNotice.isNullOrBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(palette.cardElevated)
                            .border(1.dp, palette.accent.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = state.statusNotice.orEmpty(),
                            color = palette.ink,
                            fontSize = 12.5.sp,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = palette.inkSoft,
                            modifier = Modifier
                                .size(16.dp)
                                .clickable { actions.onDismissNotice() }
                        )
                    }
                }
            }

            if (showAuthDialog) {
                AlertDialog(
                    onDismissRequest = { showAuthDialog = false },
                    backgroundColor = palette.cardElevated,
                    contentColor = palette.ink,
                    shape = RoundedCornerShape(20.dp),
                    title = {
                        Text(
                            if (state.isEnglish) "Sign in" else "Вход в аккаунт",
                            color = palette.ink,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                if (state.isEnglish) {
                                    "Sign in to sync your subscription across Android and PC."
                                } else {
                                    "Войдите, чтобы подписка работала и на Android, и на ПК."
                                },
                                color = palette.inkSoft,
                                fontSize = 13.sp
                            )
                            MiragePrimaryButton(
                                text = if (state.isEnglish) "Continue with Google" else "Войти через Google",
                                onClick = {
                                    showAuthDialog = false
                                    actions.onSignInGoogle()
                                }
                            )
                            MirageSecondaryButton(
                                text = if (state.isEnglish) "Open Telegram Bot" else "Открыть Telegram-бота",
                                onClick = {
                                    showAuthDialog = false
                                    actions.onSignInTelegram()
                                }
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showAuthDialog = false }) {
                            Text(if (state.isEnglish) "Close" else "Закрыть", color = palette.inkSoft)
                        }
                    }
                )
            }

            if (showPlansDialog) {
                AlertDialog(
                    onDismissRequest = { showPlansDialog = false },
                    backgroundColor = palette.cardElevated,
                    contentColor = palette.ink,
                    shape = RoundedCornerShape(20.dp),
                    title = {
                        Text(
                            if (state.isEnglish) "Subscription Plans" else "Тарифы подписки",
                            color = palette.ink,
                            fontWeight = FontWeight.Bold
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            state.subscriptionPlans.forEach { plan ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(palette.card)
                                        .border(1.dp, palette.cardStroke, RoundedCornerShape(14.dp))
                                        .clickable {
                                            showPlansDialog = false
                                            actions.onOpenPlanPayment(plan)
                                        }
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(plan.label(state.isEnglish), color = palette.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                        if (!plan.badge.isNullOrBlank()) {
                                            Text(plan.badge.orEmpty(), color = palette.accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                    Text("${plan.priceRub} ₽", color = palette.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            if (state.subscriptionPlans.isEmpty()) {
                                Text(
                                    if (state.isEnglish) "Plans are loading..." else "Загрузка тарифов...",
                                    color = palette.inkSoft,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { actions.onOpenBotUrl() }) {
                            Text(if (state.isEnglish) "Telegram Bot" else "Telegram-бот", color = palette.accent)
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showPlansDialog = false }) {
                            Text(if (state.isEnglish) "Close" else "Закрыть", color = palette.inkSoft)
                        }
                    }
                )
            }
        }
    }
}

@Composable
private fun MirageHomeScreen(
    state: MirageUiState,
    actions: MirageActions,
    onOpenSettings: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenPlans: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isEnglish = state.isEnglish
    val isConnected = state.vpnState == VpnState.CONNECTED
    val isConnecting = state.vpnState == VpnState.CONNECTING
    val isDisconnecting = state.vpnState == VpnState.DISCONNECTING
    val isPaid = state.selectedPlanId != MirageConstants.PLAN_FREE &&
        state.paidNodes.any { it.id == state.selectedPlanId }

    val statusText = when {
        isConnected -> if (isEnglish) "Protected" else "Подключено"
        isConnecting -> if (isEnglish) "Connecting…" else "Подключение…"
        isDisconnecting -> if (isEnglish) "Disconnecting…" else "Отключение…"
        else -> if (isEnglish) "Disconnected" else "Отключено"
    }
    val statusColor = when {
        isConnected -> palette.good
        isConnecting -> palette.warn
        else -> palette.inkSoft
    }

    Column(modifier = Modifier.fillMaxSize()) {
        MirageUnifiedHeader(
            title = "Mirage",
            subtitle = "NAUA Security",
            isRefreshing = state.isRefreshing,
            hasUpdate = state.hasUpdate,
            isEnglish = isEnglish,
            onToggleLanguage = actions.onToggleLanguage,
            onRefresh = actions.onRefresh,
            onOpenSettings = onOpenSettings,
            onOpenUpdate = actions.onOpenUpdate
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(10.dp))

            MirageConnectButton(
                vpnState = state.vpnState,
                animationsEnabled = state.areAnimationsEnabled,
                onClick = actions.onToggleConnect
            )

            Spacer(Modifier.height(10.dp))

            Text(
                text = statusText,
                color = statusColor,
                fontSize = 20.sp,
                fontWeight = FontWeight.Bold
            )

            val subLine = buildString {
                if (state.activeServerTag.isNotBlank()) append(state.activeServerTag)
                if (state.activePingMs in 1..9998) {
                    if (isNotEmpty()) append(" · ")
                    append("${state.activePingMs} ${if (isEnglish) "ms" else "мс"}")
                } else if (isConnected && state.sessionSeconds > 0) {
                    if (isNotEmpty()) append(" · ")
                    append(formatSessionDuration(state.sessionSeconds))
                }
            }
            if (subLine.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subLine,
                    color = palette.inkSoft,
                    fontSize = 12.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            if (isConnected) {
                Spacer(Modifier.height(14.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(palette.card)
                        .border(1.dp, palette.cardStroke, RoundedCornerShape(16.dp))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(horizontalAlignment = Alignment.Start) {
                        Text(if (isEnglish) "Download" else "Загрузка", color = palette.inkSoft, fontSize = 11.sp)
                        Text("↓ ${state.downloadSpeed}", color = palette.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (isEnglish) "Session" else "Сессия", color = palette.inkSoft, fontSize = 11.sp)
                        Text(formatSessionDuration(state.sessionSeconds), color = palette.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text(if (isEnglish) "Upload" else "Отдача", color = palette.inkSoft, fontSize = 11.sp)
                        Text("↑ ${state.uploadSpeed}", color = palette.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            MiragePlanSelector(
                isEnglish = isEnglish,
                selectedPlanId = state.selectedPlanId,
                paidNodes = state.paidNodes,
                freeNodes = state.freeNodes,
                preferredFreeNodeKey = state.preferredFreeNodeKey,
                onSelectPlan = actions.onSelectPlan,
                onSelectFreeNode = actions.onSelectFreeNode,
                onOpenFreePicker = actions.onOpenFreePicker
            )

            if (isPaid) {
                Spacer(Modifier.height(12.dp))
                MirageProtocolSelector(
                    selectedProtocol = state.selectedProtocol,
                    showHysteria2 = state.showHysteria2Option,
                    onSelect = actions.onSelectProtocol
                )
            }

            Spacer(Modifier.height(20.dp))

            // Account & Subscription card
            MirageSectionCard {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val email = state.userEmail.orEmpty()
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    state.isSignedIn && email.isNotBlank() ->
                                        if (state.isEmailMasked) maskEmail(email) else email
                                    else -> if (isEnglish) "Mirage Account" else "Аккаунт Mirage"
                                },
                                color = palette.ink,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = when {
                                    state.isSubscriptionActive ->
                                        if (isEnglish) "Premium active · ${state.subscriptionDaysLeft} d left"
                                        else "Premium активен · осталось ${state.subscriptionDaysLeft} дн."
                                    state.isSignedIn ->
                                        if (isEnglish) "Free plan"
                                        else "Бесплатный тариф"
                                    else ->
                                        if (isEnglish) "Sign in for Netherlands & Turkey nodes"
                                        else "Войдите для доступа к Нидерландам и Турции"
                                },
                                color = if (state.isSubscriptionActive) palette.good else palette.inkSoft,
                                fontSize = 12.sp
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!state.isSignedIn) {
                            MiragePrimaryButton(
                                text = if (isEnglish) "Sign in" else "Войти",
                                modifier = Modifier.weight(1f),
                                onClick = onOpenAuth
                            )
                        } else {
                            MiragePrimaryButton(
                                text = if (isEnglish) "Extend" else "Продлить",
                                modifier = Modifier.weight(1f),
                                onClick = onOpenPlans
                            )
                            MirageSecondaryButton(
                                text = if (isEnglish) "Export" else "Экспорт",
                                modifier = Modifier.weight(1f),
                                onClick = actions.onExportConfig
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))

            Text(
                text = "v${state.versionLabel}",
                color = palette.inkFaint,
                fontSize = 11.sp
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MirageSettingsScreen(
    state: MirageUiState,
    actions: MirageActions,
    onBack: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenDns: () -> Unit,
    onOpenWebsites: () -> Unit,
    onOpenLogs: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenPlans: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isEnglish = state.isEnglish

    Column(modifier = Modifier.fillMaxSize()) {
        MirageUnifiedHeader(
            title = if (isEnglish) "Settings" else "Настройки",
            isSubScreen = true,
            isEnglish = isEnglish,
            onBack = onBack
        )

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionTitle(if (isEnglish) "Account" else "Аккаунт")
            MirageSectionCard {
                Column {
                    if (state.isSignedIn) {
                        MirageNavRow(
                            title = if (state.isEmailMasked) maskEmail(state.userEmail.orEmpty()) else state.userEmail.orEmpty(),
                            subtitle = if (state.isSubscriptionActive) {
                                if (isEnglish) "Active · ${state.subscriptionDaysLeft} d" else "Активна · ${state.subscriptionDaysLeft} дн."
                            } else {
                                if (isEnglish) "No active subscription" else "Нет активной подписки"
                            },
                            onClick = onOpenPlans
                        )
                        MirageRowDivider()
                        MirageToggleRow(
                            title = if (isEnglish) "Hide email" else "Скрывать почту",
                            checked = state.isEmailMasked,
                            onCheckedChange = actions.onToggleMaskEmail
                        )
                        MirageRowDivider()
                        MirageNavRow(
                            title = if (isEnglish) "Refresh subscription" else "Обновить подписку",
                            onClick = actions.onRefreshSubscription
                        )
                        MirageRowDivider()
                        MirageNavRow(
                            title = if (isEnglish) "Sign out" else "Выйти из аккаунта",
                            onClick = actions.onSignOut
                        )
                    } else {
                        MirageNavRow(
                            title = if (isEnglish) "Sign in" else "Войти в аккаунт",
                            subtitle = if (isEnglish) "Google or Telegram" else "Google или Telegram",
                            onClick = onOpenAuth
                        )
                    }
                }
            }

            SectionTitle(if (isEnglish) "Appearance" else "Внешний вид")
            MirageSectionCard {
                Column {
                    MirageNavRow(
                        title = if (isEnglish) "Theme & Accent" else "Тема и цвет",
                        subtitle = if (state.themePreset == MirageConstants.THEME_NEW_YEAR) {
                            if (isEnglish) "New Year" else "Новогодняя"
                        } else {
                            if (isEnglish) "Dark" else "Тёмная"
                        },
                        onClick = onOpenAppearance
                    )
                    MirageRowDivider()
                    MirageToggleRow(
                        title = if (isEnglish) "Animations" else "Анимации",
                        checked = state.areAnimationsEnabled,
                        onCheckedChange = actions.onToggleAnimations
                    )
                    MirageRowDivider()
                    MirageNavRow(
                        title = if (isEnglish) "Language" else "Язык",
                        subtitle = if (isEnglish) "English" else "Русский",
                        onClick = actions.onToggleLanguage
                    )
                }
            }

            SectionTitle(if (isEnglish) "Connection & Routing" else "Подключение и маршрутизация")
            MirageSectionCard {
                Column {
                    MirageToggleRow(
                        title = if (isEnglish) "Russian sites direct (.ru)" else "Сайты .ru напрямую",
                        checked = state.isDirectRuEnabled,
                        onCheckedChange = actions.onToggleDirectRu
                    )
                    MirageRowDivider()
                    MirageToggleRow(
                        title = "Kill Switch",
                        checked = state.isKillSwitchEnabled,
                        onCheckedChange = actions.onToggleKillSwitch
                    )
                    MirageRowDivider()
                    MirageToggleRow(
                        title = if (isEnglish) "Auto-start" else "Автозапуск",
                        checked = state.isAutoStartEnabled,
                        onCheckedChange = actions.onToggleAutoStart
                    )
                    MirageRowDivider()
                    MirageNavRow(
                        title = "DNS",
                        subtitle = state.selectedDnsId.ifBlank { DnsServer.DEFAULT_ID },
                        onClick = onOpenDns
                    )
                    MirageRowDivider()
                    MirageNavRow(
                        title = if (isEnglish) "Bypass websites" else "Сайты в обход VPN",
                        subtitle = "${state.customWebsites.size}",
                        onClick = onOpenWebsites
                    )
                    if (actions.onOpenAppsScreen != null) {
                        MirageRowDivider()
                        MirageNavRow(
                            title = if (isEnglish) "Apps split tunneling" else "Приложения в обход VPN",
                            onClick = { actions.onOpenAppsScreen?.invoke() }
                        )
                    }
                }
            }

            SectionTitle(if (isEnglish) "Diagnostics" else "Диагностика")
            MirageSectionCard {
                Column {
                    MirageNavRow(
                        title = if (isEnglish) "Connection logs" else "Журнал подключений",
                        onClick = onOpenLogs
                    )
                    MirageRowDivider()
                    MirageNavRow(
                        title = if (isEnglish) "Export config" else "Экспорт конфигурации",
                        onClick = actions.onExportConfig
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MirageAppearanceScreen(
    state: MirageUiState,
    actions: MirageActions,
    onBack: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isEnglish = state.isEnglish

    Column(modifier = Modifier.fillMaxSize()) {
        MirageUnifiedHeader(
            title = if (isEnglish) "Appearance" else "Внешний вид",
            isSubScreen = true,
            isEnglish = isEnglish,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            SectionTitle(if (isEnglish) "Theme" else "Тема")
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ThemeChoiceChip(
                    label = if (isEnglish) "Dark" else "Тёмная",
                    selected = state.themePreset != MirageConstants.THEME_NEW_YEAR,
                    modifier = Modifier.weight(1f),
                    onClick = { actions.onSelectTheme(MirageConstants.THEME_DARK) }
                )
                ThemeChoiceChip(
                    label = if (isEnglish) "New Year" else "Новогодняя",
                    selected = state.themePreset == MirageConstants.THEME_NEW_YEAR,
                    modifier = Modifier.weight(1f),
                    onClick = { actions.onSelectTheme(MirageConstants.THEME_NEW_YEAR) }
                )
            }

            SectionTitle(if (isEnglish) "Accent color" else "Акцентный цвет")
            MirageSectionCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    MirageAccentSwatches.forEach { argb ->
                        val selected = state.accentColorArgb == argb
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb.toInt()))
                                .border(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) Color.White else Color(0x33FFFFFF),
                                    shape = CircleShape
                                )
                                .clickable { actions.onSelectAccentColor(argb) },
                            contentAlignment = Alignment.Center
                        ) {
                            if (selected) {
                                Icon(Icons.Default.Check, null, tint = Color.Black, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            MirageSecondaryButton(
                text = if (isEnglish) "Reset to defaults" else "Сбросить оформление",
                onClick = actions.onResetAppearance
            )
        }
    }
}

@Composable
private fun MirageDnsScreen(
    state: MirageUiState,
    actions: MirageActions,
    onBack: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isEnglish = state.isEnglish
    var customInput by remember(state.customDnsUrl) { mutableStateOf(state.customDnsUrl) }

    Column(modifier = Modifier.fillMaxSize()) {
        MirageUnifiedHeader(title = "DNS", isSubScreen = true, isEnglish = isEnglish, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MirageSectionCard {
                Column {
                    DnsServer.BUILT_IN.forEachIndexed { idx, dns ->
                        val selected = state.selectedDnsId == dns.id || (state.selectedDnsId.isBlank() && dns.id == DnsServer.DEFAULT_ID)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { actions.onSelectDns(dns.id) }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(dns.id.replaceFirstChar { it.uppercase() }, color = palette.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                Text(dns.url, color = palette.inkSoft, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (selected) {
                                Icon(Icons.Default.Check, null, tint = palette.accent, modifier = Modifier.size(18.dp))
                            }
                        }
                        if (idx < DnsServer.BUILT_IN.lastIndex) MirageRowDivider()
                    }
                }
            }

            SectionTitle(if (isEnglish) "Custom DoH URL" else "Свой DoH DNS")
            OutlinedTextField(
                value = customInput,
                onValueChange = { customInput = it },
                singleLine = true,
                placeholder = { Text("https://dns.example/dns-query", color = palette.inkFaint, fontSize = 12.sp) },
                colors = TextFieldDefaults.outlinedTextFieldColors(
                    textColor = palette.ink,
                    focusedBorderColor = palette.accent,
                    unfocusedBorderColor = palette.cardStroke,
                    cursorColor = palette.accent
                ),
                modifier = Modifier.fillMaxWidth()
            )
            MiragePrimaryButton(
                text = if (isEnglish) "Save custom DNS" else "Сохранить свой DNS",
                onClick = { actions.onSaveCustomDns(customInput.trim()) }
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MirageWebsitesScreen(
    state: MirageUiState,
    actions: MirageActions,
    onBack: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isEnglish = state.isEnglish
    var domainInput by remember { mutableStateOf("") }

    Column(modifier = Modifier.fillMaxSize()) {
        MirageUnifiedHeader(
            title = if (isEnglish) "Bypass websites" else "Сайты в обход",
            isSubScreen = true,
            isEnglish = isEnglish,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = domainInput,
                    onValueChange = { domainInput = it },
                    singleLine = true,
                    placeholder = { Text("example.ru", color = palette.inkFaint, fontSize = 12.sp) },
                    colors = TextFieldDefaults.outlinedTextFieldColors(
                        textColor = palette.ink,
                        focusedBorderColor = palette.accent,
                        unfocusedBorderColor = palette.cardStroke,
                        cursorColor = palette.accent
                    ),
                    modifier = Modifier.weight(1f)
                )
                MiragePrimaryButton(
                    text = "+",
                    onClick = {
                        val cleaned = domainInput.trim()
                        if (cleaned.isNotEmpty()) {
                            actions.onAddWebsite(cleaned)
                            domainInput = ""
                        }
                    }
                )
            }

            if (state.customWebsites.isEmpty()) {
                Text(
                    if (isEnglish) "No custom bypass domains added yet." else "Список пользовательских доменов пуст.",
                    color = palette.inkSoft,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                MirageSectionCard {
                    Column {
                        state.customWebsites.forEachIndexed { idx, site ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    site.domain,
                                    color = if (site.isEnabled) palette.ink else palette.inkSoft,
                                    fontSize = 13.5.sp,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable { actions.onToggleWebsite(site.domain, !site.isEnabled) }
                                )
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Remove",
                                    tint = palette.bad,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clickable { actions.onRemoveWebsite(site.domain) }
                                )
                            }
                            if (idx < state.customWebsites.lastIndex) MirageRowDivider()
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun MirageLogsScreen(
    state: MirageUiState,
    actions: MirageActions,
    onBack: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isEnglish = state.isEnglish

    Column(modifier = Modifier.fillMaxSize()) {
        MirageUnifiedHeader(
            title = if (isEnglish) "Logs" else "Журнал",
            isSubScreen = true,
            isEnglish = isEnglish,
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiragePrimaryButton(
                    text = if (isEnglish) "Copy" else "Копировать",
                    modifier = Modifier.weight(1f),
                    onClick = actions.onCopyLogs
                )
                MirageSecondaryButton(
                    text = if (isEnglish) "Clear" else "Очистить",
                    modifier = Modifier.weight(1f),
                    onClick = actions.onClearLogs
                )
            }
            MirageSectionCard(modifier = Modifier.weight(1f)) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Text(
                        text = state.logsText.ifBlank { if (isEnglish) "No logs yet." else "Журнал пуст." },
                        color = palette.inkSoft,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    val palette = LocalMiragePalette.current
    Text(
        text = text.uppercase(),
        color = palette.inkSoft,
        fontSize = 11.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 6.dp, top = 4.dp)
    )
}

@Composable
private fun ThemeChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalMiragePalette.current
    Box(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) palette.pillActiveBg else palette.card)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) palette.accent else palette.cardStroke,
                shape = RoundedCornerShape(14.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) palette.accent else palette.ink,
            fontSize = 13.5.sp,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun MiragePrimaryButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalMiragePalette.current
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.accent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = Color(0xFF2A1706), fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun MirageSecondaryButton(
    text: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val palette = LocalMiragePalette.current
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(palette.cardElevated)
            .border(1.dp, palette.cardStroke, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(text = text, color = palette.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun maskEmail(email: String): String {
    val at = email.indexOf('@')
    if (at <= 1) return "***"
    return "${email[0]}***${email.substring(at)}"
}
