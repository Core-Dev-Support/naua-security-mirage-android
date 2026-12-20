package com.naua_security_mirage.shared.ui

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.DropdownMenu
import androidx.compose.material.DropdownMenuItem
import androidx.compose.material.Icon
import androidx.compose.material.Switch
import androidx.compose.material.SwitchDefaults
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.naua_security_mirage.app.data.config.PaidNode
import com.naua_security_mirage.app.data.model.VlessServer
import com.naua_security_mirage.app.data.model.VpnState
import com.naua_security_mirage.app.data.repository.FreeNodeHelper
import com.naua_security_mirage.shared.MirageConstants
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun MirageBackdrop(
    palette: MiragePalette,
    animationsEnabled: Boolean,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(palette.bgTop, palette.bgMid, palette.bgBottom)
                )
            )
    ) {
        if (palette.isNewYear && animationsEnabled) {
            NewYearSnowCanvas()
        }
        content()
    }
}

@Composable
private fun NewYearSnowCanvas() {
    val transition = rememberInfiniteTransition()
    val tick by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12_000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )
    val flakes = remember {
        List(28) { idx ->
            val fx = ((idx * 37 + 13) % 100) / 100f
            val fy = ((idx * 53 + 7) % 100) / 100f
            val r = 1.6f + (idx % 4) * 0.9f
            val speed = 0.6f + (idx % 5) * 0.18f
            val alpha = 0.16f + (idx % 4) * 0.08f
            floatArrayOf(fx, fy, r, speed, alpha)
        }
    }
    Canvas(modifier = Modifier.fillMaxSize()) {
        for (f in flakes) {
            val y = ((f[1] + tick * f[3]) % 1f) * size.height
            val drift = sin((tick * 2 * PI + f[0] * 10).toDouble()).toFloat() * 14f
            val x = (f[0] * size.width + drift).coerceIn(0f, size.width)
            drawCircle(
                color = Color.White.copy(alpha = f[4]),
                radius = f[2].dp.toPx(),
                center = Offset(x, y)
            )
        }
    }
}

@Composable
fun MirageUnifiedHeader(
    title: String,
    subtitle: String? = null,
    isSubScreen: Boolean = false,
    isRefreshing: Boolean = false,
    hasUpdate: Boolean = false,
    isEnglish: Boolean = false,
    onBack: () -> Unit = {},
    onToggleLanguage: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenUpdate: () -> Unit = {}
) {
    val palette = LocalMiragePalette.current
    val spinTransition = rememberInfiniteTransition()
    val rotation by spinTransition.animateFloat(
        initialValue = 0f,
        targetValue = if (isRefreshing) 360f else 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        )
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (isSubScreen) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(palette.card)
                    .border(1.dp, palette.cardStroke, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.ArrowBack,
                    contentDescription = "Back",
                    tint = palette.ink,
                    modifier = Modifier.size(18.dp)
                )
            }
            Spacer(Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = palette.ink,
                fontSize = if (isSubScreen) 18.sp else 21.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    color = palette.inkSoft,
                    fontSize = 11.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (!isSubScreen) {
            if (hasUpdate) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(palette.accent.copy(alpha = 0.18f))
                        .border(1.dp, palette.accent.copy(alpha = 0.65f), RoundedCornerShape(50))
                        .clickable(onClick = onOpenUpdate)
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = if (isEnglish) "Update" else "Обнова",
                        color = palette.accent,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(Modifier.width(8.dp))
            }

            Box(
                modifier = Modifier
                    .height(34.dp)
                    .clip(RoundedCornerShape(50))
                    .background(palette.card)
                    .border(1.dp, palette.cardStroke, RoundedCornerShape(50))
                    .clickable(onClick = onToggleLanguage)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (isEnglish) "EN" else "RU",
                    color = palette.ink,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.card)
                    .border(1.dp, palette.cardStroke, CircleShape)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = "Refresh",
                    tint = palette.ink,
                    modifier = Modifier
                        .size(17.dp)
                        .rotate(if (isRefreshing) rotation else 0f)
                )
            }
            Spacer(Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(palette.card)
                    .border(1.dp, palette.cardStroke, CircleShape)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = "Settings",
                    tint = palette.ink,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
fun MirageConnectButton(
    vpnState: VpnState,
    animationsEnabled: Boolean,
    onClick: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isConnected = vpnState == VpnState.CONNECTED
    val isConnecting = vpnState == VpnState.CONNECTING || vpnState == VpnState.DISCONNECTING

    val infinite = rememberInfiniteTransition()
    val pulse by infinite.animateFloat(
        initialValue = 1f,
        targetValue = if (animationsEnabled && isConnecting) 1.07f else if (animationsEnabled && isConnected) 1.03f else 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 750 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )
    val glowAlpha by infinite.animateFloat(
        initialValue = if (isConnecting) 0.25f else if (isConnected) 0.42f else 0.08f,
        targetValue = if (isConnecting) 0.85f else if (isConnected) 0.72f else 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isConnecting) 750 else 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    val ringColor = when {
        isConnected -> palette.accent
        isConnecting -> palette.warn
        else -> palette.cardStroke
    }
    val iconColor = if (isConnected) Color(0xFF2A1706) else palette.accent

    Box(
        modifier = Modifier
            .size(220.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        // Outer glow
        Canvas(
            modifier = Modifier
                .size(220.dp)
                .scale(pulse)
        ) {
            val baseColor = if (isConnected || isConnecting) palette.accent else Color(0xFF2A2E3F)
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        baseColor.copy(alpha = glowAlpha),
                        baseColor.copy(alpha = glowAlpha * 0.25f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = size.minDimension / 2f
                )
            )
            drawCircle(
                color = ringColor.copy(alpha = if (isConnected || isConnecting) 0.65f else 0.35f),
                radius = size.minDimension * 0.39f,
                style = Stroke(width = 2.dp.toPx())
            )
        }

        // Core button disc
        Box(
            modifier = Modifier
                .size(144.dp)
                .clip(CircleShape)
                .background(
                    if (isConnected) {
                        Brush.verticalGradient(listOf(palette.accent, palette.accentDeep))
                    } else {
                        Brush.verticalGradient(listOf(palette.cardElevated, palette.card))
                    }
                )
                .border(
                    width = 1.5.dp,
                    color = if (isConnected) Color(0x66FFFFFF) else palette.accent.copy(alpha = 0.45f),
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.size(48.dp)) {
                val stroke = Stroke(width = 4.2.dp.toPx(), cap = StrokeCap.Round)
                val arcSize = Size(size.width * 0.78f, size.height * 0.78f)
                val topLeft = Offset((size.width - arcSize.width) / 2f, size.height * 0.14f)
                drawArc(
                    color = iconColor,
                    startAngle = -55f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = stroke
                )
                drawLine(
                    color = iconColor,
                    start = Offset(size.width / 2f, size.height * 0.04f),
                    end = Offset(size.width / 2f, size.height * 0.44f),
                    strokeWidth = 4.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
    }
}

@Composable
fun MiragePlanSelector(
    isEnglish: Boolean,
    selectedPlanId: String,
    paidNodes: List<PaidNode>,
    freeNodes: List<VlessServer>,
    preferredFreeNodeKey: String?,
    onSelectPlan: (String) -> Unit,
    onSelectFreeNode: (String?) -> Unit,
    onOpenFreePicker: () -> Unit
) {
    val palette = LocalMiragePalette.current
    val isPaid = selectedPlanId != MirageConstants.PLAN_FREE && paidNodes.any { it.id == selectedPlanId }
    val activePaidNode = paidNodes.firstOrNull { it.id == selectedPlanId } ?: paidNodes.firstOrNull()
    var showFreeMenu by remember { mutableStateOf(false) }
    var showPaidMenu by remember { mutableStateOf(false) }

    val freeText = if (isEnglish) "Free" else "Бесплатный"
    val paidText = activePaidNode?.label(isEnglish) ?: if (isEnglish) "Paid" else "Платный"

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(palette.pillBg)
            .border(1.dp, palette.cardStroke, RoundedCornerShape(50))
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Free pill + picker
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (!isPaid) palette.pillActiveBg else Color.Transparent)
                    .border(
                        width = if (!isPaid) 1.dp else 0.dp,
                        color = if (!isPaid) palette.accent.copy(alpha = 0.7f) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .clickable {
                        if (isPaid) {
                            onSelectPlan(MirageConstants.PLAN_FREE)
                        } else {
                            onOpenFreePicker()
                            showFreeMenu = true
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = freeText,
                    color = if (!isPaid) palette.ink else palette.inkSoft,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (!isPaid) {
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = palette.accent,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = showFreeMenu,
                onDismissRequest = { showFreeMenu = false },
                modifier = Modifier.background(palette.cardElevated)
            ) {
                DropdownMenuItem(
                    onClick = {
                        showFreeMenu = false
                        onSelectFreeNode(null)
                    }
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val selected = preferredFreeNodeKey.isNullOrBlank()
                        Text(
                            text = if (isEnglish) "Automatic · fastest" else "Автоматически · самый быстрый",
                            color = if (selected) palette.accent else palette.ink,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                        )
                        if (selected) {
                            Spacer(Modifier.width(8.dp))
                            Icon(Icons.Default.Check, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                val tagCounts = freeNodes.groupingBy { it.tag }.eachCount()
                val seen = mutableMapOf<String, Int>()
                freeNodes.forEach { server ->
                    val key = FreeNodeHelper.freeNodeKey(server)
                    val selected = key == preferredFreeNodeKey
                    val n = (seen[server.tag] ?: 0) + 1
                    seen[server.tag] = n
                    val label = if ((tagCounts[server.tag] ?: 1) > 1) "${server.tag} #$n" else server.tag
                    val ping = if (server.pingMs in 1..9998) {
                        "${server.pingMs} ${if (isEnglish) "ms" else "мс"}"
                    } else {
                        if (isEnglish) "timeout" else "таймаут"
                    }
                    DropdownMenuItem(
                        onClick = {
                            showFreeMenu = false
                            onSelectFreeNode(key)
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "$label · $ping",
                                color = if (selected) palette.accent else palette.ink,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Default.Check, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.width(4.dp))

        // Paid pill + picker
        Box {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (isPaid) palette.pillActiveBg else Color.Transparent)
                    .border(
                        width = if (isPaid) 1.dp else 0.dp,
                        color = if (isPaid) palette.accent.copy(alpha = 0.7f) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .clickable {
                        if (!isPaid && activePaidNode != null) {
                            onSelectPlan(activePaidNode.id)
                        } else if (paidNodes.isNotEmpty()) {
                            showPaidMenu = true
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = paidText,
                    color = if (isPaid) palette.ink else palette.inkSoft,
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                if (paidNodes.isNotEmpty()) {
                    Spacer(Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = null,
                        tint = if (isPaid) palette.accent else palette.inkSoft,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            DropdownMenu(
                expanded = showPaidMenu,
                onDismissRequest = { showPaidMenu = false },
                modifier = Modifier.background(palette.cardElevated)
            ) {
                paidNodes.forEach { node ->
                    val selected = node.id == selectedPlanId
                    DropdownMenuItem(
                        onClick = {
                            showPaidMenu = false
                            onSelectPlan(node.id)
                        }
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = node.label(isEnglish),
                                color = if (selected) palette.accent else palette.ink,
                                fontSize = 13.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                            )
                            if (selected) {
                                Spacer(Modifier.width(8.dp))
                                Icon(Icons.Default.Check, null, tint = palette.accent, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MirageProtocolSelector(
    selectedProtocol: String,
    showHysteria2: Boolean,
    onSelect: (String) -> Unit
) {
    val palette = LocalMiragePalette.current
    val items = buildList {
        add(MirageConstants.PROTOCOL_AUTO to "Auto")
        add(MirageConstants.PROTOCOL_XHTTP to "XHTTP")
        if (showHysteria2) add(MirageConstants.PROTOCOL_HYSTERIA2 to "Hysteria 2")
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(palette.pillBg)
            .border(1.dp, palette.cardStroke, RoundedCornerShape(50))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        items.forEach { (id, label) ->
            val selected = selectedProtocol == id
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) palette.pillActiveBg else Color.Transparent)
                    .border(
                        width = if (selected) 1.dp else 0.dp,
                        color = if (selected) palette.accent.copy(alpha = 0.65f) else Color.Transparent,
                        shape = RoundedCornerShape(50)
                    )
                    .clickable { onSelect(id) }
                    .padding(horizontal = 13.dp, vertical = 6.dp)
            ) {
                Text(
                    text = label,
                    color = if (selected) palette.accent else palette.inkSoft,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
fun MirageSectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val palette = LocalMiragePalette.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(palette.card)
            .border(1.dp, palette.cardStroke, RoundedCornerShape(18.dp))
    ) {
        content()
    }
}

@Composable
fun MirageNavRow(
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit
) {
    val palette = LocalMiragePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = palette.inkSoft, fontSize = 12.sp)
            }
        }
        Icon(
            imageVector = Icons.Default.KeyboardArrowRight,
            contentDescription = null,
            tint = palette.inkSoft,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun MirageToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val palette = LocalMiragePalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, color = palette.ink, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, color = palette.inkSoft, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.width(8.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.accent,
                uncheckedThumbColor = Color(0xFFB8BCCB),
                uncheckedTrackColor = palette.switchOff
            )
        )
    }
}

@Composable
fun MirageRowDivider() {
    val palette = LocalMiragePalette.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(1.dp)
            .background(palette.cardStroke)
    )
}

fun formatSessionDuration(seconds: Long): String {
    val h = seconds / 3600
    val m = (seconds % 3600) / 60
    val s = seconds % 60
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
