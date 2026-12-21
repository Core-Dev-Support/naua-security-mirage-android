package com.naua_security_mirage.app.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.sin

/**
 * Crisp vector-drawn Santa sleigh & 4 reindeer banner displayed directly above
 * the "Готовые темы" section header in the Appearance screen.
 * True transparency over any theme/wallpaper, with optional gentle twinkle.
 */
class ThemeSantaSleighView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val workPath = Path()
    private val workPath2 = Path()
    private val workRect = RectF()

    private var animateEnabled = true
    private var animPhase = 0f
    private var lastFrameNs = 0L

    private val sleighBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFD93838.toInt() }
    private val sleighDarkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFA62428.toInt() }
    private val sleighTrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF2C96B.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val runnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE5BA5D.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val giftPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF5D073.toInt() }

    private val santaRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE23B3B.toInt() }
    private val santaSkinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF7CFAF.toInt() }
    private val santaWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF8F9FA.toInt() }
    private val santaBeltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1F242D.toInt() }
    private val santaGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFF3CA68.toInt() }
    private val reinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFEED28E.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val deerBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val deerBellyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val deerLegPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val deerAntlerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val deerHarnessPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD93E3E.toInt()
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val trailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFDF8A.toInt() }
    private val sparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFEAB0.toInt() }
    private val nosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF4D5A.toInt() }
    private val noseGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val snowDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!animateEnabled || !isShown || !isAttachedToWindow) return
            val now = System.nanoTime()
            val dt = if (lastFrameNs == 0L) 0.016f else ((now - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
            lastFrameNs = now
            animPhase += dt
            invalidate()
            postDelayed(this, 33L)
        }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        if (animateEnabled == enabled) return
        animateEnabled = enabled
        removeCallbacks(frameRunnable)
        lastFrameNs = 0L
        if (enabled && isShown && isAttachedToWindow) {
            post(frameRunnable)
        } else {
            invalidate()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (animateEnabled && isShown) {
            lastFrameNs = 0L
            post(frameRunnable)
        }
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameRunnable)
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        removeCallbacks(frameRunnable)
        if (visibility == VISIBLE && animateEnabled && isAttachedToWindow) {
            lastFrameNs = 0L
            post(frameRunnable)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        // Scale nicely so sleigh + 4 reindeer span ~190dp wide, sitting cleanly over the header
        val d = density * 1.12f
        val bobY = if (animateEnabled) sin(animPhase * 2.1f) * 1.4f * density else 0f
        val originX = 76f * d
        val originY = h * 0.62f + bobY

        sleighTrimPaint.strokeWidth = 1.6f * d
        runnerPaint.strokeWidth = 1.9f * d
        reinPaint.strokeWidth = 0.85f * d
        deerLegPaint.strokeWidth = 1.6f * d
        deerAntlerPaint.strokeWidth = 1.0f * d
        deerHarnessPaint.strokeWidth = 1.5f * d

        // Subtle ambient snowflakes around header
        drawSnowDot(canvas, originX + 122f * d, originY - 12f * d, 1.3f * d, 90)
        drawSnowDot(canvas, originX + 42f * d, originY - 22f * d, 1.1f * d, 65)
        drawSnowDot(canvas, originX + 150f * d, originY + 8f * d, 1.0f * d, 75)

        // Magical golden stardust & 4-point sparkle trail behind the sleigh
        val trailCount = 18
        for (i in 1..trailCount) {
            val frac = 1f - i / (trailCount + 1f)
            val tx = originX - (18f + i * 3.1f) * d
            val ty = originY + (3.5f - (i % 4) * 3.2f) * d +
                sin(i * 1.1f + (if (animateEnabled) animPhase * 2.8f else 0f)) * 2.4f * d
            val tw = if (animateEnabled) 0.55f + 0.45f * sin(animPhase * 4.2f + i * 1.3f) else 0.9f
            trailPaint.alpha = (frac * tw * 225f).toInt().coerceIn(0, 255)
            canvas.drawCircle(tx, ty, (0.65f + frac * 1.15f) * d, trailPaint)
        }
        drawFourPointStar(canvas, originX - 28f * d, originY - 1.5f * d, 4.2f * d, twAlpha(0f))
        drawFourPointStar(canvas, originX - 42f * d, originY + 5.5f * d, 3.0f * d, twAlpha(1.7f))
        drawFourPointStar(canvas, originX - 52f * d, originY - 6.0f * d, 2.2f * d, twAlpha(3.1f))

        canvas.save()
        canvas.translate(originX, originY)
        canvas.rotate(-3.5f)

        // 1. Far-side pair of reindeer (slightly darker & higher for 3D formation)
        drawReindeer(canvas, rx = 39f * d, ry = 0.5f * d, d = d, farSide = true, hasRedNose = false, legOffset = 0.6f)
        drawReindeer(canvas, rx = 68f * d, ry = -4.0f * d, d = d, farSide = true, hasRedNose = false, legOffset = -0.3f)

        // 2. Golden reins linking Santa's hands to all 4 reindeer
        workPath.reset()
        workPath.moveTo(4f * d, -1.5f * d)
        workPath.quadTo(22f * d, 2.5f * d, 44f * d, -3.5f * d)
        workPath.moveTo(4f * d, -1.5f * d)
        workPath.quadTo(35f * d, 2.0f * d, 73f * d, -8.0f * d)
        workPath.moveTo(4f * d, -1.5f * d)
        workPath.quadTo(44f * d, 4.0f * d, 86f * d, -3.0f * d)
        canvas.drawPath(workPath, reinPaint)

        // 3. Wrapped gift boxes tucked behind Santa
        // Green gift box with gold ribbon
        giftPaint.color = 0xFF288A56.toInt()
        workRect.set(-19.5f * d, -8.5f * d, -12.0f * d, -1.0f * d)
        canvas.drawRoundRect(workRect, 1.0f * d, 1.0f * d, giftPaint)
        canvas.drawRect(-16.4f * d, -8.5f * d, -15.1f * d, -1.0f * d, ribbonPaint)
        canvas.drawRect(-19.5f * d, -5.4f * d, -12.0f * d, -4.1f * d, ribbonPaint)

        // Red gift box with gold ribbon
        giftPaint.color = 0xFFE34242.toInt()
        workRect.set(-13.5f * d, -10.5f * d, -7.2f * d, -3.5f * d)
        canvas.drawRoundRect(workRect, 1.0f * d, 1.0f * d, giftPaint)
        canvas.drawRect(-11.0f * d, -10.5f * d, -9.7f * d, -3.5f * d, ribbonPaint)

        // Small teal gift box
        giftPaint.color = 0xFF39A9B8.toInt()
        workRect.set(-15.8f * d, -5.2f * d, -9.2f * d, 1.5f * d)
        canvas.drawRoundRect(workRect, 0.9f * d, 0.9f * d, giftPaint)

        // 4. Santa Claus
        // Coat torso
        workRect.set(-6.5f * d, -5.5f * d, 4.8f * d, 5.5f * d)
        canvas.drawRoundRect(workRect, 3.2f * d, 3.2f * d, santaRedPaint)
        // Belt & gold buckle
        canvas.drawRect(-6.3f * d, 1.0f * d, 4.6f * d, 2.8f * d, santaBeltPaint)
        canvas.drawRect(-0.5f * d, 0.6f * d, 2.2f * d, 3.2f * d, santaGoldPaint)
        // Forward rein arm & white cuff/mitten
        deerLegPaint.color = 0xFFE23B3B.toInt()
        deerLegPaint.strokeWidth = 2.6f * d
        canvas.drawLine(1.5f * d, -2.5f * d, 5.8f * d, -1.2f * d, deerLegPaint)
        canvas.drawCircle(6.1f * d, -1.1f * d, 1.5f * d, santaWhitePaint)
        // Head
        canvas.drawCircle(-0.8f * d, -8.8f * d, 3.5f * d, santaSkinPaint)
        // Rosy cheek
        giftPaint.color = 0x80F07178.toInt()
        canvas.drawCircle(0.6f * d, -8.1f * d, 1.0f * d, giftPaint)
        // Fluffy white beard
        workPath.reset()
        workPath.moveTo(-3.9f * d, -8.2f * d)
        workPath.quadTo(-0.5f * d, -2.0f * d, 3.2f * d, -6.9f * d)
        workPath.quadTo(0.8f * d, -9.5f * d, -3.9f * d, -8.2f * d)
        workPath.close()
        canvas.drawPath(workPath, santaWhitePaint)
        // Red hat + white fur cuff + pom-pom
        workPath.reset()
        workPath.moveTo(-4.4f * d, -11.0f * d)
        workPath.quadTo(-5.2f * d, -17.2f * d, -9.4f * d, -14.2f * d)
        workPath.quadTo(-3.2f * d, -13.6f * d, 2.5f * d, -11.0f * d)
        workPath.close()
        canvas.drawPath(workPath, santaRedPaint)
        workRect.set(-4.8f * d, -11.9f * d, 2.9f * d, -9.9f * d)
        canvas.drawRoundRect(workRect, 1.0f * d, 1.0f * d, santaWhitePaint)
        canvas.drawCircle(-9.7f * d, -14.0f * d, 1.55f * d, santaWhitePaint)

        // 5. Ornate crimson-and-gold sleigh & curled golden runner
        canvas.drawLine(-15.5f * d, 10.5f * d, -13.8f * d, 14.5f * d, sleighTrimPaint)
        canvas.drawLine(5.5f * d, 10.5f * d, 7.2f * d, 14.5f * d, sleighTrimPaint)
        workPath2.reset()
        workPath2.moveTo(-24f * d, 14.5f * d)
        workPath2.lineTo(13.5f * d, 14.5f * d)
        workPath2.cubicTo(20.5f * d, 14.5f * d, 24.5f * d, 9.8f * d, 20.5f * d, 6.5f * d)
        canvas.drawPath(workPath2, runnerPaint)

        // Sleigh body shadow & main body
        workPath.reset()
        workPath.moveTo(-23f * d, 0.2f * d)
        workPath.quadTo(-21f * d, 11.2f * d, -4f * d, 11.2f * d)
        workPath.lineTo(11.5f * d, 11.2f * d)
        workPath.cubicTo(17.5f * d, 11.2f * d, 19.5f * d, 3.8f * d, 15.8f * d, 1.2f * d)
        workPath.quadTo(11.5f * d, 4.2f * d, 4.5f * d, 4.2f * d)
        workPath.lineTo(-12.5f * d, 4.2f * d)
        workPath.quadTo(-18f * d, -2.0f * d, -23f * d, 0.2f * d)
        workPath.close()
        canvas.drawPath(workPath, sleighBodyPaint)

        // Subtle inner sleigh base stripe for depth
        workPath2.reset()
        workPath2.moveTo(-18.5f * d, 8.8f * d)
        workPath2.lineTo(11.2f * d, 8.8f * d)
        sleighDarkPaint.strokeWidth = 2.0f * d
        sleighDarkPaint.style = Paint.Style.STROKE
        canvas.drawPath(workPath2, sleighDarkPaint)
        sleighDarkPaint.style = Paint.Style.FILL

        // Gold top scroll trim
        workPath2.reset()
        workPath2.moveTo(-23f * d, 0.2f * d)
        workPath2.quadTo(-18f * d, -2.0f * d, -12.5f * d, 4.2f * d)
        workPath2.lineTo(4.5f * d, 4.2f * d)
        workPath2.quadTo(11.5f * d, 4.2f * d, 15.8f * d, 1.2f * d)
        canvas.drawPath(workPath2, sleighTrimPaint)

        // 6. Near-side pair of reindeer (lead Rudolph with glowing red nose!)
        drawReindeer(canvas, rx = 47f * d, ry = 4.2f * d, d = d, farSide = false, hasRedNose = false, legOffset = -0.4f)
        drawReindeer(canvas, rx = 79f * d, ry = 0.8f * d, d = d, farSide = false, hasRedNose = true, legOffset = 0.5f)

        canvas.restore()
    }

    private fun drawReindeer(
        canvas: Canvas,
        rx: Float,
        ry: Float,
        d: Float,
        farSide: Boolean,
        hasRedNose: Boolean,
        legOffset: Float
    ) {
        val bodyCol = if (farSide) 0xFF7B5030.toInt() else 0xFFA26B41.toInt()
        val bellyCol = if (farSide) 0xFF9F714C.toInt() else 0xFFD4A373.toInt()
        val legCol = if (farSide) 0xFF5D3A21.toInt() else 0xFF794E2E.toInt()
        val antlerCol = if (farSide) 0xFF4B2F1B.toInt() else 0xFF6B4427.toInt()

        deerBodyPaint.color = bodyCol
        deerBellyPaint.color = bellyCol
        deerLegPaint.color = legCol
        deerLegPaint.strokeWidth = 1.65f * d
        deerAntlerPaint.color = antlerCol

        val stride = if (animateEnabled) sin(animPhase * 6.5f + legOffset * PI.toFloat()) * 1.4f * d else legOffset * 1.6f * d

        // Back & front legs (dynamic running pose)
        canvas.drawLine(rx - 7.5f * d, ry + 2.5f * d, rx - 13.5f * d - stride, ry + 10.5f * d, deerLegPaint)
        canvas.drawLine(rx - 5.5f * d, ry + 2.5f * d, rx - 9.5f * d + stride * 0.6f, ry + 11.2f * d, deerLegPaint)
        canvas.drawLine(rx + 4.5f * d, ry + 1.5f * d, rx + 9.5f * d + stride, ry + 8.5f * d, deerLegPaint)
        canvas.drawLine(rx + 6.0f * d, ry + 1.5f * d, rx + 11.0f * d - stride * 0.5f, ry + 7.2f * d, deerLegPaint)

        // Tail
        canvas.drawCircle(rx - 10.8f * d, ry - 0.5f * d, 1.4f * d, deerBellyPaint)

        // Body ellipse
        workRect.set(rx - 10.5f * d, ry - 4.2f * d, rx + 8.0f * d, ry + 4.2f * d)
        canvas.drawOval(workRect, deerBodyPaint)
        // Warm belly highlight
        workRect.set(rx - 7.5f * d, ry + 0.2f * d, rx + 6.0f * d, ry + 3.6f * d)
        canvas.drawOval(workRect, deerBellyPaint)

        // Neck & head
        workPath.reset()
        workPath.moveTo(rx + 4.5f * d, ry - 2.0f * d)
        workPath.lineTo(rx + 9.8f * d, ry - 11.2f * d)
        workPath.lineTo(rx + 12.6f * d, ry - 9.8f * d)
        workPath.lineTo(rx + 8.0f * d, ry + 1.0f * d)
        workPath.close()
        canvas.drawPath(workPath, deerBodyPaint)

        // Red harness strap
        canvas.drawLine(rx + 3.0f * d, ry - 3.6f * d, rx + 5.8f * d, ry + 3.5f * d, deerHarnessPaint)

        // Snout / head oval
        workRect.set(rx + 8.2f * d, ry - 13.5f * d, rx + 15.8f * d, ry - 8.8f * d)
        canvas.drawOval(workRect, deerBodyPaint)

        // Ear
        workPath.reset()
        workPath.moveTo(rx + 9.2f * d, ry - 12.8f * d)
        workPath.lineTo(rx + 7.2f * d, ry - 16.0f * d)
        workPath.lineTo(rx + 10.8f * d, ry - 13.0f * d)
        workPath.close()
        canvas.drawPath(workPath, deerBodyPaint)

        // Branching antlers
        workPath2.reset()
        workPath2.moveTo(rx + 9.8f * d, ry - 13.0f * d)
        workPath2.lineTo(rx + 7.5f * d, ry - 19.5f * d)
        workPath2.moveTo(rx + 8.5f * d, ry - 16.2f * d)
        workPath2.lineTo(rx + 11.0f * d, ry - 18.2f * d)
        workPath2.moveTo(rx + 11.2f * d, ry - 13.0f * d)
        workPath2.lineTo(rx + 12.4f * d, ry - 18.8f * d)
        workPath2.moveTo(rx + 11.8f * d, ry - 15.8f * d)
        workPath2.lineTo(rx + 14.5f * d, ry - 17.2f * d)
        canvas.drawPath(workPath2, deerAntlerPaint)

        // Rudolph's glowing red nose
        if (hasRedNose) {
            val nx = rx + 15.6f * d
            val ny = ry - 10.9f * d
            val pulse = if (animateEnabled) 0.85f + 0.25f * sin(animPhase * 4.8f) else 1f
            val glowR = 5.5f * d * pulse
            noseGlowPaint.shader = RadialGradient(
                nx, ny, glowR,
                intArrayOf(0xAAFF4D5A.toInt(), 0x33FF4D5A.toInt(), Color.TRANSPARENT),
                floatArrayOf(0f, 0.45f, 1f),
                Shader.TileMode.CLAMP
            )
            canvas.drawCircle(nx, ny, glowR, noseGlowPaint)
            canvas.drawCircle(nx, ny, 1.45f * d, nosePaint)
        }
    }

    private fun drawFourPointStar(canvas: Canvas, cx: Float, cy: Float, r: Float, alpha: Int) {
        sparklePaint.alpha = alpha.coerceIn(0, 255)
        val inner = r * 0.28f
        workPath.reset()
        workPath.moveTo(cx, cy - r)
        workPath.lineTo(cx + inner, cy - inner)
        workPath.lineTo(cx + r, cy)
        workPath.lineTo(cx + inner, cy + inner)
        workPath.lineTo(cx, cy + r)
        workPath.lineTo(cx - inner, cy + inner)
        workPath.lineTo(cx - r, cy)
        workPath.lineTo(cx - inner, cy - inner)
        workPath.close()
        canvas.drawPath(workPath, sparklePaint)
    }

    private fun drawSnowDot(canvas: Canvas, cx: Float, cy: Float, r: Float, alpha: Int) {
        snowDotPaint.alpha = alpha
        canvas.drawCircle(cx, cy, r, snowDotPaint)
    }

    private fun twAlpha(offset: Float): Int {
        if (!animateEnabled) return 215
        return (150 + 100 * sin(animPhase * 3.8f + offset)).toInt().coerceIn(80, 255)
    }
}
