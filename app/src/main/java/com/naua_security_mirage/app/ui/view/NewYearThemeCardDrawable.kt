package com.naua_security_mirage.app.ui.view

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.Drawable

/**
 * Custom rounded-card background for the New Year theme preset matching the
 * deep navy-teal -> indigo -> warm golden-amber gradient, soft bokeh lights,
 * tiny snow specks, and crisp golden glowing border when selected.
 */
class NewYearThemeCardDrawable(
    private val selected: Boolean,
    private val density: Float
) : Drawable() {

    private val rect = RectF()
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bokehPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }

    private var cachedW = 0f
    private var cachedH = 0f

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return

        val corner = 18f * density
        val inset = (if (selected) 2.2f else 1.0f) * density
        rect.set(
            bounds.left + inset,
            bounds.top + inset,
            bounds.right - inset,
            bounds.bottom - inset
        )

        if (w != cachedW || h != cachedH) {
            cachedW = w
            cachedH = h
            fillPaint.shader = LinearGradient(
                rect.left, rect.top,
                rect.right, rect.bottom,
                if (selected) {
                    intArrayOf(
                        0xFF132D49.toInt(),
                        0xFF212B54.toInt(),
                        0xFF423634.toInt(),
                        0xFF5D462E.toInt()
                    )
                } else {
                    intArrayOf(
                        0xEB132437.toInt(),
                        0xEB1A243E.toInt(),
                        0xEB2A2627.toInt(),
                        0xEB352D26.toInt()
                    )
                },
                floatArrayOf(0f, 0.42f, 0.78f, 1f),
                Shader.TileMode.CLAMP
            )
        }

        // Soft outer golden glow when selected
        if (selected) {
            outerGlowPaint.color = 0x33F2CA6B
            outerGlowPaint.strokeWidth = 4.2f * density
            canvas.drawRoundRect(rect, corner, corner, outerGlowPaint)
        }

        // Clip interior decorations to card bounds
        canvas.save()
        val clipPath = android.graphics.Path().apply {
            addRoundRect(rect, corner - 1f, corner - 1f, android.graphics.Path.Direction.CW)
        }
        canvas.clipPath(clipPath)

        // Base gradient fill
        canvas.drawRoundRect(rect, corner, corner, fillPaint)

        // Warm golden bokeh lights on the right side
        val bokehAlpha = if (selected) 1f else 0.45f
        drawBokeh(canvas, rect.right - w * 0.22f, rect.top + h * 0.72f, h * 0.44f, 0x42F5C76A, bokehAlpha)
        drawBokeh(canvas, rect.right - w * 0.11f, rect.top + h * 0.56f, h * 0.34f, 0x38FFD98C, bokehAlpha)
        drawBokeh(canvas, rect.right - w * 0.32f, rect.top + h * 0.42f, h * 0.28f, 0x26E09B4B, bokehAlpha)
        drawBokeh(canvas, rect.left + w * 0.14f, rect.top + h * 0.22f, h * 0.36f, 0x2238B6FF, bokehAlpha)

        // Delicate tiny snow specks inside card
        starPaint.alpha = if (selected) 210 else 110
        canvas.drawCircle(rect.left + w * 0.56f, rect.top + h * 0.67f, 1.35f * density, starPaint)
        starPaint.alpha = if (selected) 120 else 65
        canvas.drawCircle(rect.left + w * 0.42f, rect.top + h * 0.24f, 1.0f * density, starPaint)
        canvas.drawCircle(rect.right - w * 0.18f, rect.top + h * 0.28f, 0.9f * density, starPaint)

        canvas.restore()

        // Crisp border stroke
        strokePaint.color = if (selected) 0xFFF2CA6B.toInt() else 0xFF394F67.toInt()
        strokePaint.strokeWidth = (if (selected) 1.75f else 1.0f) * density
        canvas.drawRoundRect(rect, corner, corner, strokePaint)
    }

    private fun drawBokeh(canvas: Canvas, cx: Float, cy: Float, radius: Float, baseColor: Int, scale: Float) {
        val alpha = ((Color.alpha(baseColor)) * scale).toInt().coerceIn(0, 255)
        val innerColor = Color.argb(alpha, Color.red(baseColor), Color.green(baseColor), Color.blue(baseColor))
        bokehPaint.shader = RadialGradient(
            cx, cy, radius,
            intArrayOf(innerColor, Color.TRANSPARENT),
            floatArrayOf(0f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radius, bokehPaint)
    }

    override fun setAlpha(alpha: Int) {
        fillPaint.alpha = alpha
        strokePaint.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        fillPaint.colorFilter = colorFilter
        strokePaint.colorFilter = colorFilter
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
