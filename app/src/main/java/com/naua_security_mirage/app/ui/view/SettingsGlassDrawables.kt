package com.naua_security_mirage.app.ui.view

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

enum class SettingsIconCategory(
    val darkStart: Int,
    val darkEnd: Int,
    val darkBorder: Int,
    val darkIcon: Int,
    val lightStart: Int,
    val lightEnd: Int,
    val lightBorder: Int,
    val lightIcon: Int
) {
    ACCOUNT(
        darkStart = 0xFF123B3B.toInt(),
        darkEnd = 0xFF0E2436.toInt(),
        darkBorder = 0x5C34D399,
        darkIcon = 0xFF6EE7B7.toInt(),
        lightStart = 0xFFE6F7F2.toInt(),
        lightEnd = 0xFFD8F2EA.toInt(),
        lightBorder = 0x6610B981,
        lightIcon = 0xFF047857.toInt()
    ),
    VIP(
        darkStart = 0xFF4B3818.toInt(),
        darkEnd = 0xFF202D47.toInt(),
        darkBorder = 0x8CF2CA6B.toInt(),
        darkIcon = 0xFFFDE68A.toInt(),
        lightStart = 0xFFFEF5DC.toInt(),
        lightEnd = 0xFFFDE8B8.toInt(),
        lightBorder = 0x99D97706.toInt(),
        lightIcon = 0xFFB45309.toInt()
    ),
    QR(
        darkStart = 0xFF163B5C.toInt(),
        darkEnd = 0xFF182342.toInt(),
        darkBorder = 0x6B60A5FA,
        darkIcon = 0xFF93C5FD.toInt(),
        lightStart = 0xFFE6F0FE.toInt(),
        lightEnd = 0xFFD8E7FD.toInt(),
        lightBorder = 0x663B82F6,
        lightIcon = 0xFF1D4ED8.toInt()
    ),
    NOTIF(
        darkStart = 0xFF133457.toInt(),
        darkEnd = 0xFF11223B.toInt(),
        darkBorder = 0x6138BDF8,
        darkIcon = 0xFF7DD3FC.toInt(),
        lightStart = 0xFFE5F5FE.toInt(),
        lightEnd = 0xFFD5EEFD.toInt(),
        lightBorder = 0x660284C7,
        lightIcon = 0xFF0369A1.toInt()
    ),
    PRIVACY(
        darkStart = 0xFF422B18.toInt(),
        darkEnd = 0xFF211D30.toInt(),
        darkBorder = 0x61FBBF24,
        darkIcon = 0xFFFCD34D.toInt(),
        lightStart = 0xFFFEF6E2.toInt(),
        lightEnd = 0xFFFDECC2.toInt(),
        lightBorder = 0x66D97706,
        lightIcon = 0xFFB45309.toInt()
    ),
    DANGER(
        darkStart = 0xFF3F1D2E.toInt(),
        darkEnd = 0xFF1D2036.toInt(),
        darkBorder = 0x5CFB7185,
        darkIcon = 0xFFFDA4AF.toInt(),
        lightStart = 0xFFFEECEF.toInt(),
        lightEnd = 0xFFFDDCE2.toInt(),
        lightBorder = 0x66E11D48,
        lightIcon = 0xFFBE123C.toInt()
    ),
    APPEARANCE(
        darkStart = 0xFF342152.toInt(),
        darkEnd = 0xFF182848.toInt(),
        darkBorder = 0x66C084FC,
        darkIcon = 0xFFD8B4FE.toInt(),
        lightStart = 0xFFF3ECFE.toInt(),
        lightEnd = 0xFFE9DDFD.toInt(),
        lightBorder = 0x669333EA,
        lightIcon = 0xFF7E22CE.toInt()
    ),
    BACKUP(
        darkStart = 0xFF1D2C5A.toInt(),
        darkEnd = 0xFF15213D.toInt(),
        darkBorder = 0x66818CF8,
        darkIcon = 0xFFA5B4FC.toInt(),
        lightStart = 0xFFEBEEFE.toInt(),
        lightEnd = 0xFFDDE3FD.toInt(),
        lightBorder = 0x664F46E5,
        lightIcon = 0xFF4338CA.toInt()
    ),
    ANIMATIONS(
        darkStart = 0xFF451E45.toInt(),
        darkEnd = 0xFF2B2438.toInt(),
        darkBorder = 0x66F472B6,
        darkIcon = 0xFFF9A8D4.toInt(),
        lightStart = 0xFFFDECF6.toInt(),
        lightEnd = 0xFFFBDCEB.toInt(),
        lightBorder = 0x66DB2777,
        lightIcon = 0xFFBE185D.toInt()
    ),
    SPLIT(
        darkStart = 0xFF0F3A42.toInt(),
        darkEnd = 0xFF10253A.toInt(),
        darkBorder = 0x612DD4BF,
        darkIcon = 0xFF5EEAD4.toInt(),
        lightStart = 0xFFE6FAF7.toInt(),
        lightEnd = 0xFFD4F4EF.toInt(),
        lightBorder = 0x660D9488,
        lightIcon = 0xFF0F766E.toInt()
    ),
    DIAG(
        darkStart = 0xFF113A47.toInt(),
        darkEnd = 0xFF102934.toInt(),
        darkBorder = 0x6122D3EE,
        darkIcon = 0xFF67E8F9.toInt(),
        lightStart = 0xFFE5F8FC.toInt(),
        lightEnd = 0xFFD3F2F8.toInt(),
        lightBorder = 0x660891B2,
        lightIcon = 0xFF0E7490.toInt()
    ),
    DIAG_OK(
        darkStart = 0xFF113D34.toInt(),
        darkEnd = 0xFF102536.toInt(),
        darkBorder = 0x6134D399,
        darkIcon = 0xFF6EE7B7.toInt(),
        lightStart = 0xFFE6FAF2.toInt(),
        lightEnd = 0xFFD4F5E8.toInt(),
        lightBorder = 0x66059669,
        lightIcon = 0xFF047857.toInt()
    ),
    UPDATE(
        darkStart = 0xFF14365C.toInt(),
        darkEnd = 0xFF172745.toInt(),
        darkBorder = 0x6660A5FA,
        darkIcon = 0xFF93C5FD.toInt(),
        lightStart = 0xFFE8F1FE.toInt(),
        lightEnd = 0xFFD9E7FD.toInt(),
        lightBorder = 0x662563EB,
        lightIcon = 0xFF1D4ED8.toInt()
    )
}

enum class SettingsCardVariant {
    NORMAL,
    HIGHLIGHTED,
    CTA,
    DANGER_CTA,
    DIALOG
}

/**
 * Pure-Canvas rounded-square icon tile (minSdk 23 safe) matching the modern
 * glassmorphic settings style. Supports vivid active (ON) and muted frosted
 * inactive (OFF) states with no corner dots.
 */
class SettingsIconTileDrawable(
    private val category: SettingsIconCategory,
    private val isLight: Boolean,
    private val density: Float,
    private val active: Boolean = true
) : Drawable() {

    companion object {
        const val INACTIVE_ICON_DARK = 0xFF64748B.toInt()
        const val INACTIVE_ICON_LIGHT = 0xFF94A3B8.toInt()
    }

    private val rect = RectF()
    private val clipPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }

    private var cachedW = 0f
    private var cachedH = 0f

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return

        val corner = 12f * density
        val inset = 0.6f * density
        rect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )

        if (w != cachedW || h != cachedH) {
            cachedW = w
            cachedH = h
            val startColor = when {
                !active && isLight -> 0xFFF1F5F9.toInt()
                !active -> 0xAD162030.toInt()
                isLight -> category.lightStart
                else -> category.darkStart
            }
            val endColor = when {
                !active && isLight -> 0xFFE2E8F0.toInt()
                !active -> 0xB50F172A.toInt()
                isLight -> category.lightEnd
                else -> category.darkEnd
            }
            fillPaint.shader = LinearGradient(
                rect.left, rect.top,
                rect.right, rect.bottom,
                startColor,
                endColor,
                Shader.TileMode.CLAMP
            )
            clipPath.reset()
            clipPath.addRoundRect(rect, corner, corner, Path.Direction.CW)
        }

        canvas.save()
        canvas.clipPath(clipPath)
        canvas.drawRoundRect(rect, corner, corner, fillPaint)

        specularPaint.color = when {
            !active && isLight -> 0x33FFFFFF
            !active -> 0x0CFFFFFF
            isLight -> 0x55FFFFFF
            else -> 0x24FFFFFF
        }
        specularPaint.strokeWidth = 1f * density
        val topY = rect.top + 0.8f * density
        canvas.drawLine(rect.left + corner * 0.45f, topY, rect.right - corner * 0.45f, topY, specularPaint)
        canvas.restore()

        strokePaint.color = when {
            !active && isLight -> 0xFFCBD5E1.toInt()
            !active -> 0x2894A3B8
            isLight -> category.lightBorder
            else -> category.darkBorder
        }
        strokePaint.strokeWidth = 1f * density
        canvas.drawRoundRect(rect, corner, corner, strokePaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        specularPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        specularPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

/**
 * Pure-Canvas glassmorphic card background (minSdk 23 safe) supporting normal cards,
 * highlighted VIP/active cards with bokeh lights, CTA buttons, and danger actions.
 */
class SettingsGlassCardDrawable(
    private val isNewYear: Boolean,
    private val isLight: Boolean,
    private val variant: SettingsCardVariant = SettingsCardVariant.NORMAL,
    private val cornerRadiusDp: Float = 18f,
    private val density: Float
) : Drawable() {

    private val rect = RectF()
    private val clipPath = Path()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
    }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
    }
    private val bokehPaint1 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bokehPaint2 = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bokehPaint3 = Paint(Paint.ANTI_ALIAS_FLAG)

    private var cachedW = 0f
    private var cachedH = 0f
    private var bokeh1Cx = 0f
    private var bokeh1Cy = 0f
    private var bokeh1R = 0f
    private var bokeh2Cx = 0f
    private var bokeh2Cy = 0f
    private var bokeh2R = 0f
    private var bokeh3Cx = 0f
    private var bokeh3Cy = 0f
    private var bokeh3R = 0f

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return

        val corner = cornerRadiusDp * density
        val inset = when {
            variant == SettingsCardVariant.HIGHLIGHTED && !isLight -> 2.0f * density
            else -> 0.8f * density
        }
        rect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )

        if (w != cachedW || h != cachedH) {
            cachedW = w
            cachedH = h
            rebuildShaders(w, h, corner)
        }

        // Soft outer glow for highlighted cards in dark/New Year themes
        if (variant == SettingsCardVariant.HIGHLIGHTED && !isLight) {
            outerGlowPaint.color = if (isNewYear) 0x2EF2CA6B else 0x2438BDF8
            outerGlowPaint.strokeWidth = (if (isNewYear) 3.6f else 3.2f) * density
            canvas.drawRoundRect(rect, corner, corner, outerGlowPaint)
        }

        canvas.save()
        canvas.clipPath(clipPath)

        // Base fill
        canvas.drawRoundRect(rect, corner, corner, fillPaint)

        // Bokeh lights and snow specks for highlighted cards
        if (variant == SettingsCardVariant.HIGHLIGHTED && !isLight) {
            if (isNewYear) {
                canvas.drawCircle(bokeh1Cx, bokeh1Cy, bokeh1R, bokehPaint1)
                canvas.drawCircle(bokeh2Cx, bokeh2Cy, bokeh2R, bokehPaint2)
                canvas.drawCircle(bokeh3Cx, bokeh3Cy, bokeh3R, bokehPaint3)

                starPaint.alpha = 200
                canvas.drawCircle(rect.left + w * 0.56f, rect.top + h * 0.68f, 1.3f * density, starPaint)
                starPaint.alpha = 120
                canvas.drawCircle(rect.left + w * 0.42f, rect.top + h * 0.24f, 1.0f * density, starPaint)
                starPaint.alpha = 115
                canvas.drawCircle(rect.right - w * 0.18f, rect.top + h * 0.28f, 0.9f * density, starPaint)
            } else {
                canvas.drawCircle(bokeh1Cx, bokeh1Cy, bokeh1R, bokehPaint1)
            }
        }

        // Subtle inner top specular hairline on glass surfaces
        if (!isLight && variant != SettingsCardVariant.DANGER_CTA) {
            specularPaint.color = when {
                variant == SettingsCardVariant.DIALOG && isNewYear -> 0x22FFF0C8
                variant == SettingsCardVariant.DIALOG -> 0x20FFFFFF
                variant == SettingsCardVariant.HIGHLIGHTED && isNewYear -> 0x30FFF0C8
                variant == SettingsCardVariant.HIGHLIGHTED -> 0x26E0F2FE
                isNewYear -> 0x14FFF0C8
                else -> 0x16FFFFFF
            }
            specularPaint.strokeWidth = 1f * density
            val topY = rect.top + 0.9f * density
            canvas.drawLine(rect.left + corner * 0.55f, topY, rect.right - corner * 0.55f, topY, specularPaint)
        }

        canvas.restore()

        // Border stroke
        val (strokeColor, strokeWidthDp) = when (variant) {
            SettingsCardVariant.NORMAL -> when {
                isLight -> 0xFFE2E8F0.toInt() to 1.0f
                isNewYear -> 0x3D94B3D6 to 1.0f
                else -> 0x3894B3D6 to 1.0f
            }
            SettingsCardVariant.HIGHLIGHTED -> when {
                isLight -> 0xFFE8A33D.toInt() to 1.5f
                isNewYear -> 0xFFF2CA6B.toInt() to 1.6f
                else -> 0x9E38BDF8.toInt() to 1.4f
            }
            SettingsCardVariant.CTA -> when {
                isLight -> 0xFFCBD5E1.toInt() to 1.0f
                isNewYear -> 0x6BF2CA6B to 1.0f
                else -> 0x5C60A5FA to 1.0f
            }
            SettingsCardVariant.DANGER_CTA -> when {
                isLight -> 0xFFFECACA.toInt() to 1.0f
                else -> 0x52EF4444 to 1.0f
            }
            SettingsCardVariant.DIALOG -> when {
                isLight -> 0xFFE2E8F0.toInt() to 1.0f
                isNewYear -> 0x66F2CA6B to 1.2f
                else -> 0x5294B3D6 to 1.1f
            }
        }
        strokePaint.color = strokeColor
        strokePaint.strokeWidth = strokeWidthDp * density
        canvas.drawRoundRect(rect, corner, corner, strokePaint)
    }

    private fun rebuildShaders(w: Float, h: Float, corner: Float) {
        clipPath.reset()
        clipPath.addRoundRect(rect, corner, corner, Path.Direction.CW)

        fillPaint.shader = null
        when (variant) {
            SettingsCardVariant.NORMAL -> {
                if (isLight) {
                    fillPaint.color = 0xFFFFFFFF.toInt()
                } else if (isNewYear) {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xE6132437.toInt(), 0xE017233A.toInt(), 0xE622262E.toInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xE0162438.toInt(), 0xEB0F1827.toInt()),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
            }

            SettingsCardVariant.HIGHLIGHTED -> {
                if (isLight) {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xFFFFFDF6.toInt(), 0xFFFEF5E1.toInt()),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else if (isNewYear) {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(
                            0xFF132D49.toInt(),
                            0xFF212B54.toInt(),
                            0xFF423634.toInt(),
                            0xFF5D462E.toInt()
                        ),
                        floatArrayOf(0f, 0.42f, 0.78f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    bokeh1Cx = rect.right - w * 0.20f
                    bokeh1Cy = rect.top + h * 0.72f
                    bokeh1R = h.coerceAtLeast(1f) * 0.48f
                    bokehPaint1.shader = RadialGradient(
                        bokeh1Cx, bokeh1Cy, bokeh1R,
                        intArrayOf(0x3CF5C76A, Color.TRANSPARENT),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )

                    bokeh2Cx = rect.right - w * 0.08f
                    bokeh2Cy = rect.top + h * 0.44f
                    bokeh2R = h.coerceAtLeast(1f) * 0.36f
                    bokehPaint2.shader = RadialGradient(
                        bokeh2Cx, bokeh2Cy, bokeh2R,
                        intArrayOf(0x2EFFD98C, Color.TRANSPARENT),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )

                    bokeh3Cx = rect.left + w * 0.14f
                    bokeh3Cy = rect.top + h * 0.22f
                    bokeh3R = h.coerceAtLeast(1f) * 0.40f
                    bokehPaint3.shader = RadialGradient(
                        bokeh3Cx, bokeh3Cy, bokeh3R,
                        intArrayOf(0x2438B6FF, Color.TRANSPARENT),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xF2132B48.toInt(), 0xF5111E34.toInt(), 0xF2143046.toInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                    bokeh1Cx = rect.right - w * 0.16f
                    bokeh1Cy = rect.top + h * 0.24f
                    bokeh1R = h.coerceAtLeast(1f) * 0.56f
                    bokehPaint1.shader = RadialGradient(
                        bokeh1Cx, bokeh1Cy, bokeh1R,
                        intArrayOf(0x2B38BDF8, Color.TRANSPARENT),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
            }

            SettingsCardVariant.CTA -> {
                if (isLight) {
                    fillPaint.color = 0xFFF1F5F9.toInt()
                } else if (isNewYear) {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xEB192A42.toInt(), 0xE6362A22.toInt()),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xE6142C4A.toInt(), 0xF2101C30.toInt()),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
            }

            SettingsCardVariant.DANGER_CTA -> {
                fillPaint.color = if (isLight) 0xFFFEF2F2.toInt() else 0x18EF4444
            }

            SettingsCardVariant.DIALOG -> {
                if (isLight) {
                    fillPaint.color = 0xFFFFFFFF.toInt()
                } else if (isNewYear) {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xFF101D2F.toInt(), 0xFF152236.toInt(), 0xFF1D222B.toInt()),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                } else {
                    fillPaint.shader = LinearGradient(
                        rect.left, rect.top, rect.right, rect.bottom,
                        intArrayOf(0xFF121F32.toInt(), 0xFF0C1422.toInt()),
                        floatArrayOf(0f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
            }
        }
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
        specularPaint.alpha = alpha
        outerGlowPaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
        specularPaint.colorFilter = colorFilter
        outerGlowPaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
