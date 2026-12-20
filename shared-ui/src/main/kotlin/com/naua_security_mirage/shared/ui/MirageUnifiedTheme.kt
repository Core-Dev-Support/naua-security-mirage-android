package com.naua_security_mirage.shared.ui

import androidx.compose.material.MaterialTheme
import androidx.compose.material.darkColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.naua_security_mirage.shared.MirageConstants

@Immutable
data class MiragePalette(
    val bgTop: Color,
    val bgMid: Color,
    val bgBottom: Color,
    val card: Color,
    val cardElevated: Color,
    val cardStroke: Color,
    val ink: Color,
    val inkSoft: Color,
    val inkFaint: Color,
    val accent: Color,
    val accentDeep: Color,
    val pillBg: Color,
    val pillActiveBg: Color,
    val good: Color,
    val warn: Color,
    val bad: Color,
    val switchOff: Color,
    val isNewYear: Boolean
)

val MirageAccentSwatches: List<Long> = listOf(
    0xFFE8A33D, // Amber (default)
    0xFF00E5FF, // Cyan
    0xFF10B981, // Emerald
    0xFF8B5CF6, // Violet
    0xFFEF4444, // Red
    0xFFEC4899, // Pink
    0xFF3B82F6, // Blue
    0xFFF97316  // Orange
)

val LocalMiragePalette = staticCompositionLocalOf {
    buildMiragePalette(MirageConstants.THEME_DARK, 0xFFE8A33D)
}

fun buildMiragePalette(themePreset: String, accentColorArgb: Long): MiragePalette {
    val isNewYear = themePreset == MirageConstants.THEME_NEW_YEAR
    val customAccent = if (accentColorArgb != 0L) Color(accentColorArgb.toInt()) else null
    return if (isNewYear) {
        val accent = customAccent?.takeIf { accentColorArgb != 0xFFE8A33DL } ?: Color(0xFFF4B942)
        MiragePalette(
            bgTop = Color(0xFF081421),
            bgMid = Color(0xFF0E1F33),
            bgBottom = Color(0xFF13293D),
            card = Color(0xCC12283E),
            cardElevated = Color(0xE618344E),
            cardStroke = Color(0x28F4B942),
            ink = Color(0xFFF5F3EC),
            inkSoft = Color(0xFF9EB1C4),
            inkFaint = Color(0xFF71879C),
            accent = accent,
            accentDeep = Color(0xFFC98A22),
            pillBg = Color(0xB30E1F33),
            pillActiveBg = Color(0xFF1B3A54),
            good = Color(0xFF5EE0A0),
            warn = Color(0xFFF4B942),
            bad = Color(0xFFFF7A7A),
            switchOff = Color(0x33FFFFFF),
            isNewYear = true
        )
    } else {
        val accent = customAccent ?: Color(0xFFE8A33D)
        MiragePalette(
            bgTop = Color(0xFF0A0B10),
            bgMid = Color(0xFF0A0B10),
            bgBottom = Color(0xFF0E1018),
            card = Color(0xFF161821),
            cardElevated = Color(0xFF1C1F2B),
            cardStroke = Color(0x14FFFFFF),
            ink = Color(0xFFF3F1EA),
            inkSoft = Color(0xFF8A8D9E),
            inkFaint = Color(0xFF676B7D),
            accent = accent,
            accentDeep = Color(0xFFC9722A),
            pillBg = Color(0xFF14161F),
            pillActiveBg = Color(0xFF2A241C),
            good = Color(0xFF10B981),
            warn = Color(0xFFF59E0B),
            bad = Color(0xFFE06B72),
            switchOff = Color(0x26FFFFFF),
            isNewYear = false
        )
    }
}

@Composable
fun MirageUnifiedTheme(
    themePreset: String,
    accentColorArgb: Long,
    content: @Composable () -> Unit
) {
    val palette = buildMiragePalette(themePreset, accentColorArgb)
    val materialColors = darkColors(
        primary = palette.accent,
        primaryVariant = palette.accentDeep,
        secondary = palette.accent,
        background = palette.bgTop,
        surface = palette.card,
        onPrimary = Color(0xFF2A1706),
        onSecondary = Color(0xFF2A1706),
        onBackground = palette.ink,
        onSurface = palette.ink,
        error = palette.bad
    )
    CompositionLocalProvider(LocalMiragePalette provides palette) {
        MaterialTheme(
            colors = materialColors,
            content = content
        )
    }
}
