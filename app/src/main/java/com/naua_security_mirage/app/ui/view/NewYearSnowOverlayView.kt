package com.naua_security_mirage.app.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * Non-interactive festive overlay rendering a softly glowing fairy-light
 * garland along the top edge and multi-layered falling snow + rotating
 * crystalline snowflakes.
 */
class NewYearSnowOverlayView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private class Snowflake(
        var x: Float,
        var y: Float,
        val radius: Float,
        val fallSpeed: Float,
        val swayAmp: Float,
        val swayFreq: Float,
        val phase: Float,
        var angle: Float,
        val rotSpeed: Float,
        val alpha: Int,
        val layer: Int, // 0 = far dot, 1 = mid puff, 2 = near crystal
        var vx: Float = 0f,
        var vy: Float = 0f,
        var spinBoost: Float = 0f
    )

    private class TapSpark(
        var active: Boolean = false,
        var x: Float = 0f,
        var y: Float = 0f,
        var vx: Float = 0f,
        var vy: Float = 0f,
        var life: Float = 0f,
        var maxLife: Float = 0.65f,
        var radius: Float = 2f,
        var color: Int = Color.WHITE
    )

    private class Bulb(
        val x: Float,
        val y: Float,
        val colorIndex: Int,
        val phase: Float
    )

    private class PineNeedle(
        val x1: Float,
        val y1: Float,
        val x2: Float,
        val y2: Float
    )

    private val density = resources.displayMetrics.density.coerceAtLeast(1f)

    private val wirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
        strokeCap = Paint.Cap.ROUND
        color = 0xAA1B3B2B.toInt()
    }
    private val needlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.15f * density
        strokeCap = Paint.Cap.ROUND
        color = 0x8824523B.toInt()
    }
    private val bulbGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val bulbBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val bulbHighlightPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    private val snowDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val crystalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFF2F9FF.toInt()
    }

    private val garlandPath = Path()
    private val bulbs = ArrayList<Bulb>(16)
    private val pineNeedles = ArrayList<PineNeedle>(48)
    private val flakes = ArrayList<Snowflake>(52)
    private val tapSparks = Array(36) { TapSpark() }
    private var nextSparkIndex = 0
    private val sparkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val bulbPalette = intArrayOf(
        0xFFFFD166.toInt(), // warm gold
        0xFFFF4D6D.toInt(), // festive ruby
        0xFF64DFDF.toInt(), // ice cyan
        0xFF52E5A8.toInt(), // holiday emerald
        0xFFFFE8A3.toInt()  // champagne
    )
    private val bulbGlowRadius = 17f * density
    private val bulbGlowShaders = arrayOfNulls<RadialGradient>(bulbPalette.size)

    private val rng = Random(20261231L)
    private var topInsetPx = 0

    var isFestiveActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            lastFrameMs = 0L
            updateAnimationLoop()
            invalidate()
        }

    private var animationsPaused = false
    private var reducedMotion = false
    private var animTimeSec = 0f
    private var lastFrameMs = 0L
    private val frameRunnable = Runnable { invalidate() }

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO

        for (i in bulbPalette.indices) {
            val c = bulbPalette[i]
            bulbGlowShaders[i] = RadialGradient(
                0f,
                0f,
                bulbGlowRadius,
                intArrayOf(c and 0xAAFFFFFF.toInt(), c and 0x44FFFFFF, c and 0x00FFFFFF),
                floatArrayOf(0f, 0.4f, 1f),
                Shader.TileMode.CLAMP
            )
        }
    }

    fun setTopInset(insetPx: Int) {
        if (topInsetPx == insetPx) return
        topInsetPx = insetPx
        if (width > 0 && height > 0) {
            rebuildGarlandGeometry(width.toFloat())
            invalidate()
        }
    }

    fun setAnimationsPaused(paused: Boolean) {
        if (animationsPaused == paused) return
        animationsPaused = paused
        lastFrameMs = 0L
        updateAnimationLoop()
        invalidate()
    }

    fun setReducedMotion(reduced: Boolean) {
        if (reducedMotion == reduced) return
        reducedMotion = reduced
        lastFrameMs = 0L
        updateAnimationLoop()
        invalidate()
    }

    /**
     * Gently swirls nearby snowflakes outward and spawns a tiny burst of
     * winter sparkles at the tapped point without consuming touch events.
     */
    fun onTouchRipple(touchX: Float, touchY: Float) {
        if (!shouldAnimate()) return
        val w = width.toFloat()
        val h = height.toFloat()
        if (touchX < 0f || touchY < 0f || touchX > w || touchY > h) return

        val radiusPx = 115f * density
        for (i in flakes.indices) {
            val f = flakes[i]
            val drawX = f.x + sin(animTimeSec * f.swayFreq + f.phase) * f.swayAmp
            val dx = drawX - touchX
            val dy = f.y - touchY
            val dist = hypot(dx, dy)
            if (dist < radiusPx) {
                val factor = (1f - dist / radiusPx)
                val safeDist = dist.coerceAtLeast(8f * density)
                val nx = dx / safeDist
                val ny = dy / safeDist
                val impulse = (145f + f.layer * 45f) * density * factor
                f.vx = (f.vx + nx * impulse).coerceIn(-260f * density, 260f * density)
                f.vy = (f.vy + ny * impulse - 35f * density * factor).coerceIn(-220f * density, 220f * density)
                f.spinBoost = (f.spinBoost + (if (i % 2 == 0) 1f else -1f) * 260f * factor)
                    .coerceIn(-420f, 420f)
            }
        }

        for (s in 0 until 8) {
            val spark = tapSparks[nextSparkIndex]
            nextSparkIndex = (nextSparkIndex + 1) % tapSparks.size
            val angle = (s * (2.0 * PI / 8.0) + rng.nextFloat() * 0.45).toFloat()
            val speed = (38f + rng.nextFloat() * 58f) * density
            spark.active = true
            spark.x = touchX
            spark.y = touchY
            spark.vx = cos(angle) * speed
            spark.vy = sin(angle) * speed - 14f * density
            spark.life = 0f
            spark.maxLife = 0.48f + rng.nextFloat() * 0.24f
            spark.radius = (1.6f + rng.nextFloat() * 1.5f) * density
            spark.color = if (s % 2 == 0) 0xFFEAF6FF.toInt() else 0xFFFFE082.toInt()
        }
        postInvalidateOnAnimation()
    }

    private fun shouldAnimate(): Boolean {
        return isFestiveActive &&
            !animationsPaused &&
            !reducedMotion &&
            isAttachedToWindow &&
            visibility == VISIBLE &&
            width > 0 &&
            height > 0
    }

    private fun updateAnimationLoop() {
        removeCallbacks(frameRunnable)
        if (shouldAnimate()) {
            postDelayed(frameRunnable, 16L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameMs = 0L
        updateAnimationLoop()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameRunnable)
        lastFrameMs = 0L
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        lastFrameMs = 0L
        updateAnimationLoop()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return
        rebuildGarlandGeometry(w.toFloat())
        initSnowflakes(w.toFloat(), h.toFloat())
        updateAnimationLoop()
    }

    private fun rebuildGarlandGeometry(w: Float) {
        garlandPath.reset()
        bulbs.clear()
        pineNeedles.clear()

        val startY = topInsetPx + 3f * density
        val droop = 20f * density
        val swoops = 3
        val segW = w / swoops

        garlandPath.moveTo(0f, startY)
        for (s in 0 until swoops) {
            val x0 = s * segW
            val x2 = (s + 1) * segW
            val cx = (x0 + x2) * 0.5f
            val cy = startY + droop * 2f
            garlandPath.quadTo(cx, cy, x2, startY)

            // Subtle pine needles along each swoop
            val needlesPerSwoop = 14
            for (n in 1 until needlesPerSwoop) {
                val t = n / needlesPerSwoop.toFloat()
                val omt = 1f - t
                val px = omt * omt * x0 + 2f * omt * t * cx + t * t * x2
                val py = omt * omt * startY + 2f * omt * t * cy + t * t * startY
                val dir = if (n % 2 == 0) 1f else -1f
                val angle = (PI / 2.0 + dir * 0.55).toFloat()
                val len = (4.5f + (n % 3) * 1.2f) * density
                pineNeedles.add(
                    PineNeedle(
                        x1 = px,
                        y1 = py,
                        x2 = px + cos(angle) * len,
                        y2 = py + sin(angle) * len
                    )
                )
            }
        }

        // 15 evenly spaced fairy bulbs across the 3 swoops
        val totalBulbs = 15
        for (i in 0 until totalBulbs) {
            val globalT = (i + 0.5f) / totalBulbs
            val swoopFloat = globalT * swoops
            val s = swoopFloat.toInt().coerceIn(0, swoops - 1)
            val t = swoopFloat - s

            val x0 = s * segW
            val x2 = (s + 1) * segW
            val cx = (x0 + x2) * 0.5f
            val cy = startY + droop * 2f
            val omt = 1f - t

            val bx = omt * omt * x0 + 2f * omt * t * cx + t * t * x2
            val by = omt * omt * startY + 2f * omt * t * cy + t * t * startY + 3.5f * density
            bulbs.add(
                Bulb(
                    x = bx,
                    y = by,
                    colorIndex = i % bulbPalette.size,
                    phase = i * 0.85f
                )
            )
        }
    }

    private fun initSnowflakes(w: Float, h: Float) {
        flakes.clear()
        val particleRng = Random(20261224L)

        // Layer 0: far small snow dots (20)
        repeat(20) {
            flakes.add(
                Snowflake(
                    x = particleRng.nextFloat() * w,
                    y = particleRng.nextFloat() * h,
                    radius = (1.3f + particleRng.nextFloat() * 1.1f) * density,
                    fallSpeed = (18f + particleRng.nextFloat() * 16f) * density,
                    swayAmp = (6f + particleRng.nextFloat() * 8f) * density,
                    swayFreq = 0.6f + particleRng.nextFloat() * 0.6f,
                    phase = particleRng.nextFloat() * (2f * PI.toFloat()),
                    angle = 0f,
                    rotSpeed = 0f,
                    alpha = (90 + particleRng.nextInt(55)).coerceIn(0, 255),
                    layer = 0
                )
            )
        }

        // Layer 1: mid snow puffs (18)
        repeat(18) {
            flakes.add(
                Snowflake(
                    x = particleRng.nextFloat() * w,
                    y = particleRng.nextFloat() * h,
                    radius = (2.3f + particleRng.nextFloat() * 1.4f) * density,
                    fallSpeed = (30f + particleRng.nextFloat() * 22f) * density,
                    swayAmp = (10f + particleRng.nextFloat() * 12f) * density,
                    swayFreq = 0.8f + particleRng.nextFloat() * 0.7f,
                    phase = particleRng.nextFloat() * (2f * PI.toFloat()),
                    angle = 0f,
                    rotSpeed = 0f,
                    alpha = (135 + particleRng.nextInt(55)).coerceIn(0, 255),
                    layer = 1
                )
            )
        }

        // Layer 2: near detailed rotating crystalline snowflakes (14)
        repeat(14) {
            val dir = if (it % 2 == 0) 1f else -1f
            flakes.add(
                Snowflake(
                    x = particleRng.nextFloat() * w,
                    y = particleRng.nextFloat() * h,
                    radius = (4.8f + particleRng.nextFloat() * 3.6f) * density,
                    fallSpeed = (42f + particleRng.nextFloat() * 28f) * density,
                    swayAmp = (14f + particleRng.nextFloat() * 14f) * density,
                    swayFreq = 0.9f + particleRng.nextFloat() * 0.7f,
                    phase = particleRng.nextFloat() * (2f * PI.toFloat()),
                    angle = particleRng.nextFloat() * 360f,
                    rotSpeed = dir * (18f + particleRng.nextFloat() * 28f),
                    alpha = (175 + particleRng.nextInt(60)).coerceIn(0, 255),
                    layer = 2
                )
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f || !isFestiveActive) return

        var dt = 0f
        val animating = shouldAnimate()
        if (animating) {
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs > 0L) {
                dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
                animTimeSec += dt
            }
            lastFrameMs = now
        }

        // 1. Falling snow & crystalline snowflakes
        val margin = 14f * density
        val drag = if (dt > 0f) (1f - 2.6f * dt).coerceIn(0f, 1f) else 1f
        for (i in flakes.indices) {
            val f = flakes[i]
            if (animating && dt > 0f) {
                f.x += f.vx * dt
                f.y += (f.fallSpeed + f.vy) * dt
                f.angle = (f.angle + (f.rotSpeed + f.spinBoost) * dt) % 360f
                f.vx *= drag
                f.vy *= drag
                f.spinBoost *= drag
                if (f.x < -margin) f.x += w + margin * 2f
                if (f.x > w + margin) f.x -= w + margin * 2f
                if (f.y > h + margin) {
                    f.y = -margin
                    f.x = rng.nextFloat() * w
                    f.vx = 0f
                    f.vy = 0f
                    f.spinBoost = 0f
                }
            }
            val drawX = f.x + sin(animTimeSec * f.swayFreq + f.phase) * f.swayAmp

            if (f.layer < 2) {
                snowDotPaint.alpha = f.alpha
                canvas.drawCircle(drawX, f.y, f.radius, snowDotPaint)
            } else {
                drawCrystalSnowflake(canvas, drawX, f.y, f.radius, f.angle, f.alpha)
            }
        }

        // 1b. Interactive tap sparkles
        for (i in tapSparks.indices) {
            val spark = tapSparks[i]
            if (!spark.active) continue
            if (animating && dt > 0f) {
                spark.life += dt
                if (spark.life >= spark.maxLife) {
                    spark.active = false
                    continue
                }
                spark.x += spark.vx * dt
                spark.y += spark.vy * dt
                spark.vx *= drag
                spark.vy = spark.vy * drag + 42f * density * dt
            }
            val progress = (spark.life / spark.maxLife).coerceIn(0f, 1f)
            val alpha = ((1f - progress) * 230f).toInt().coerceIn(0, 255)
            sparkPaint.color = spark.color
            sparkPaint.alpha = alpha
            canvas.drawCircle(spark.x, spark.y, spark.radius * (1f - progress * 0.45f), sparkPaint)
        }

        // 2. Festive top fairy-light garland
        for (i in pineNeedles.indices) {
            val n = pineNeedles[i]
            canvas.drawLine(n.x1, n.y1, n.x2, n.y2, needlePaint)
        }
        canvas.drawPath(garlandPath, wirePaint)

        val bulbRx = 2.9f * density
        val bulbRy = 4.1f * density
        for (i in bulbs.indices) {
            val b = bulbs[i]
            val pulse = 0.62f + 0.38f * sin(animTimeSec * 2.2f + b.phase)
            val glowAlpha = (pulse * 225f).toInt().coerceIn(0, 255)
            val bodyAlpha = (180 + (pulse * 75f).toInt()).coerceIn(0, 255)

            // Outer glow
            bulbGlowPaint.shader = bulbGlowShaders[b.colorIndex]
            bulbGlowPaint.alpha = glowAlpha
            canvas.save()
            canvas.translate(b.x, b.y)
            canvas.drawCircle(0f, 0f, bulbGlowRadius, bulbGlowPaint)
            canvas.restore()

            // Colored bulb oval
            bulbBodyPaint.color = bulbPalette[b.colorIndex]
            bulbBodyPaint.alpha = bodyAlpha
            canvas.drawOval(
                b.x - bulbRx,
                b.y - bulbRy * 0.7f,
                b.x + bulbRx,
                b.y + bulbRy * 1.1f,
                bulbBodyPaint
            )

            // Specular highlight
            bulbHighlightPaint.alpha = (165 + (pulse * 85f).toInt()).coerceIn(0, 255)
            canvas.drawCircle(b.x - bulbRx * 0.28f, b.y - bulbRy * 0.1f, 0.9f * density, bulbHighlightPaint)
        }

        if (animating) {
            removeCallbacks(frameRunnable)
            postDelayed(frameRunnable, 16L)
        }
    }

    private fun drawCrystalSnowflake(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        r: Float,
        angleDeg: Float,
        alpha: Int
    ) {
        crystalPaint.alpha = alpha
        crystalPaint.strokeWidth = (r * 0.16f).coerceAtLeast(1.0f * density)

        val branchStart = r * 0.52f
        val branchTip = r * 0.84f
        val branchSpread = r * 0.24f

        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(angleDeg)
        for (arm in 0 until 6) {
            canvas.drawLine(0f, 0f, 0f, -r, crystalPaint)
            canvas.drawLine(0f, -branchStart, -branchSpread, -branchTip, crystalPaint)
            canvas.drawLine(0f, -branchStart, branchSpread, -branchTip, crystalPaint)
            canvas.rotate(60f)
        }
        canvas.restore()
    }
}
