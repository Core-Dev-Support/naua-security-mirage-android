package com.naua_security_mirage.app.ui.view

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Festive winter-night backdrop with sky gradient, twinkling stars,
 * warm holiday bokeh lights, snow-covered houses, a decorated Christmas
 * tree with wrapped gifts, soft layered snowdrifts, and periodic flying
 * Santa sleigh silhouettes.
 */
class NewYearBackdropView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : View(context, attrs) {

    private data class Star(
        val xFrac: Float,
        val yFrac: Float,
        val radiusPx: Float,
        val baseAlpha: Float,
        val speed: Float,
        val phase: Float,
        val isSparkle: Boolean
    )

    private data class BokehOrb(
        val xFrac: Float,
        val yFrac: Float,
        val radiusPx: Float,
        val driftX: Float,
        val driftY: Float,
        val speed: Float,
        val phase: Float,
        val colorIndex: Int,
        val baseAlpha: Float
    )

    private data class Ornament(
        val dxFrac: Float,
        val dyFrac: Float,
        val color: Int,
        val phase: Float
    )

    private val density = resources.displayMetrics.density.coerceAtLeast(1f)

    private val skyPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }
    private val starSparklePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        color = 0xFFEAF6FF.toInt()
    }
    private val bokehPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val driftBackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x24CFE8FF
    }
    private val driftFrontPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x33EAF6FF
    }
    private val driftRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.2f * density
        color = 0x60FFFFFF
    }

    // Distant pine & village paints
    private val distantPinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0x660E2C2D
    }
    private val houseBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xC812283A.toInt()
    }
    private val houseSidePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xC80D1F2E.toInt()
    }
    private val roofSnowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 3.2f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xB8EAF6FF.toInt()
    }
    private val windowGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val windowPanePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xE6FFD166.toInt()
    }
    private val windowFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.9f * density
        color = 0xCC12283A.toInt()
    }
    private val doorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xCC2A1A14.toInt()
    }
    private val smokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.WHITE
    }

    // Christmas tree & gift paints
    private val trunkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xD94A2E1B.toInt()
    }
    private val treeLayerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val treeSnowRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeCap = Paint.Cap.ROUND
        color = 0x8CEAF6FF.toInt()
    }
    private val ornamentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val starTopGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val starTopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFE066.toInt()
    }
    private val giftBoxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val giftRibbonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.4f * density
        strokeCap = Paint.Cap.ROUND
    }

    // Santa sleigh & reindeer paints
    private val santaSleighBodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFD62839.toInt()
    }
    private val santaSleighTrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.6f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFFFFD166.toInt()
    }
    private val santaRunnerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFFFFD166.toInt()
    }
    private val santaSackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF8C5832.toInt()
    }
    private val santaRedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFE63946.toInt()
    }
    private val santaSkinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFD2B8.toInt()
    }
    private val santaWhitePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFFFFF.toInt()
    }
    private val santaBeltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF1B1E28.toInt()
    }
    private val santaGoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFD166.toInt()
    }
    private val santaReinPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 0.95f * density
        color = 0xCCFFD166.toInt()
    }
    private val santaTrailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFFE082.toInt()
    }
    private val deerCoatPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val deerLegPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.0f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val deerCreamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFF4E2C6.toInt()
    }
    private val deerAntlerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.25f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = 0xFFE3C39D.toInt()
    }
    private val deerHoofPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFF2B1B12.toInt()
    }
    private val rudolphNoseGlowRadius = 8f * density
    private val rudolphNoseGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        shader = RadialGradient(
            0f,
            0f,
            rudolphNoseGlowRadius,
            intArrayOf(0xAAFF4D6D.toInt(), 0x44FF4D6D, 0x00FF4D6D),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
    }
    private val rudolphNosePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = 0xFFFF4D6D.toInt()
    }

    private val driftBackPath = Path()
    private val driftFrontPath = Path()
    private val driftRimPath = Path()
    private val workPath = Path()
    private val workPath2 = Path()
    private val workRect = RectF()

    private val bokehColors = intArrayOf(
        0xFFFFD166.toInt(), // warm gold
        0xFFFF5964.toInt(), // festive crimson
        0xFF7CE8FF.toInt(), // icy cyan
        0xFF38D39F.toInt()  // pine emerald
    )
    private val bokehShaders = arrayOfNulls<RadialGradient>(bokehColors.size)
    private val bokehRadiusBase = 92f * density
    private val windowGlowRadius = 22f * density
    private val windowGlowShader = RadialGradient(
        0f,
        0f,
        windowGlowRadius,
        intArrayOf(0x66FFD166, 0x26FFD166, 0x00FFD166),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )
    private val treeStarGlowRadius = 18f * density
    private val treeStarGlowShader = RadialGradient(
        0f,
        0f,
        treeStarGlowRadius,
        intArrayOf(0x99FFE066.toInt(), 0x33FFE066, 0x00FFE066),
        floatArrayOf(0f, 0.45f, 1f),
        Shader.TileMode.CLAMP
    )

    private val stars: List<Star>
    private val bokehOrbs: List<BokehOrb>
    private val treeOrnaments = listOf(
        Ornament(-0.14f, 0.24f, 0xFFFF4D6D.toInt(), 0.2f),
        Ornament(0.18f, 0.21f, 0xFFFFD166.toInt(), 1.1f),
        Ornament(-0.02f, 0.34f, 0xFF64DFDF.toInt(), 2.0f),
        Ornament(-0.16f, 0.48f, 0xFFFFE8A3.toInt(), 2.9f),
        Ornament(0.13f, 0.45f, 0xFFFF4D6D.toInt(), 3.7f),
        Ornament(-0.05f, 0.65f, 0xFFFFD166.toInt(), 4.5f),
        Ornament(0.08f, 0.72f, 0xFF52E5A8.toInt(), 5.3f)
    )

    var isFestiveActive: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            lastFrameMs = 0L
            if (value) {
                ensureStaticSceneBitmapIfVisible()
            } else {
                releaseStaticSceneBitmap()
            }
            updateAnimationLoop()
            invalidate()
        }

    private var animationsPaused = false
    private var reducedMotion = false
    private var animTimeSec = 0f
    private var lastFrameMs = 0L
    private var staticSceneBitmap: Bitmap? = null
    private val frameRunnable = Runnable { invalidate() }

    init {
        val rng = Random(20261225L)
        stars = List(30) { i ->
            Star(
                xFrac = rng.nextFloat(),
                yFrac = 0.03f + rng.nextFloat() * 0.44f,
                radiusPx = (0.9f + rng.nextFloat() * 1.4f) * density,
                baseAlpha = 0.25f + rng.nextFloat() * 0.55f,
                speed = 0.9f + rng.nextFloat() * 1.8f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                isSparkle = i % 6 == 0
            )
        }
        bokehOrbs = List(10) { i ->
            BokehOrb(
                xFrac = 0.08f + rng.nextFloat() * 0.84f,
                yFrac = 0.10f + rng.nextFloat() * 0.78f,
                radiusPx = (64f + rng.nextFloat() * 68f) * density,
                driftX = (8f + rng.nextFloat() * 14f) * density,
                driftY = (6f + rng.nextFloat() * 12f) * density,
                speed = 0.22f + rng.nextFloat() * 0.28f,
                phase = rng.nextFloat() * (2f * PI.toFloat()),
                colorIndex = i % bokehColors.size,
                baseAlpha = 0.065f + rng.nextFloat() * 0.06f
            )
        }
        for (i in bokehColors.indices) {
            val c = bokehColors[i]
            val transparent = c and 0x00FFFFFF
            bokehShaders[i] = RadialGradient(
                0f,
                0f,
                bokehRadiusBase,
                intArrayOf(c, c and 0x55FFFFFF, transparent),
                floatArrayOf(0f, 0.42f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        windowGlowPaint.shader = windowGlowShader
        starTopGlowPaint.shader = treeStarGlowShader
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
            postDelayed(frameRunnable, 18L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameMs = 0L
        ensureStaticSceneBitmapIfVisible()
        updateAnimationLoop()
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(frameRunnable)
        lastFrameMs = 0L
        releaseStaticSceneBitmap()
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        lastFrameMs = 0L
        if (this.visibility == VISIBLE && isFestiveActive) {
            ensureStaticSceneBitmapIfVisible()
        } else {
            releaseStaticSceneBitmap()
        }
        updateAnimationLoop()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        skyPaint.shader = LinearGradient(
            0f,
            0f,
            0f,
            h.toFloat(),
            intArrayOf(0xFF060E1A.toInt(), 0xFF0B1D2E.toInt(), 0xFF0F262E.toInt()),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP
        )

        val wf = w.toFloat()
        val hf = h.toFloat()

        // Back snowdrift hill
        driftBackPath.reset()
        driftBackPath.moveTo(0f, hf * 0.90f)
        driftBackPath.cubicTo(
            wf * 0.28f, hf * 0.855f,
            wf * 0.55f, hf * 0.935f,
            wf, hf * 0.885f
        )
        driftBackPath.lineTo(wf, hf)
        driftBackPath.lineTo(0f, hf)
        driftBackPath.close()

        // Front snowdrift hill + rim path
        driftFrontPath.reset()
        driftFrontPath.moveTo(0f, hf * 0.935f)
        driftFrontPath.cubicTo(
            wf * 0.32f, hf * 0.975f,
            wf * 0.68f, hf * 0.895f,
            wf, hf * 0.945f
        )
        driftFrontPath.lineTo(wf, hf)
        driftFrontPath.lineTo(0f, hf)
        driftFrontPath.close()

        driftRimPath.reset()
        driftRimPath.moveTo(0f, hf * 0.935f)
        driftRimPath.cubicTo(
            wf * 0.32f, hf * 0.975f,
            wf * 0.68f, hf * 0.895f,
            wf, hf * 0.945f
        )

        if (isFestiveActive && visibility == VISIBLE) {
            rebuildStaticSceneBitmap(w, h)
        } else {
            releaseStaticSceneBitmap()
        }
        updateAnimationLoop()
    }

    private fun releaseStaticSceneBitmap() {
        staticSceneBitmap?.recycle()
        staticSceneBitmap = null
    }

    private fun ensureStaticSceneBitmapIfVisible() {
        if (!isFestiveActive || visibility != VISIBLE || width <= 0 || height <= 0) return
        val current = staticSceneBitmap
        if (current == null || current.isRecycled || current.width != width || current.height != height) {
            rebuildStaticSceneBitmap(width, height)
        }
    }

    private fun rebuildStaticSceneBitmap(w: Int, h: Int) {
        releaseStaticSceneBitmap()
        if (w <= 0 || h <= 0) return

        staticSceneBitmap = try {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            drawStaticScene(c, w.toFloat(), h.toFloat())
            bmp
        } catch (_: Throwable) {
            // Low-RAM fallback: onDraw renders static scene directly onto View canvas.
            null
        }
    }

    private fun drawStaticScene(c: Canvas, wf: Float, hf: Float) {
        // 1. Deep winter night sky gradient
        c.drawRect(0f, 0f, wf, hf, skyPaint)

        // 2. Distant snow-dusted background pines & back snowdrift
        drawDistantPine(c, wf * 0.30f, hf * 0.886f, 22f * density, 38f * density)
        drawDistantPine(c, wf * 0.45f, hf * 0.902f, 18f * density, 30f * density)
        drawDistantPine(c, wf * 0.73f, hf * 0.900f, 20f * density, 34f * density)
        c.drawPath(driftBackPath, driftBackPaint)

        // 3. Snow-covered winter house shells
        drawCozyHouseStatic(
            canvas = c,
            cx = wf * 0.145f,
            baseY = hf * 0.908f,
            houseW = 54f * density,
            houseH = 38f * density,
            roofH = 24f * density,
            chimneyOnRight = true
        )
        drawCozyHouseStatic(
            canvas = c,
            cx = wf * 0.855f,
            baseY = hf * 0.916f,
            houseW = 58f * density,
            houseH = 42f * density,
            roofH = 26f * density,
            chimneyOnRight = false
        )

        // 4. Front snowdrift hill + rim highlight
        c.drawPath(driftFrontPath, driftFrontPaint)
        c.drawPath(driftRimPath, driftRimPaint)

        // 5. Christmas tree evergreen tiers & wrapped gifts
        drawChristmasTreeStatic(
            canvas = c,
            cx = wf * 0.61f,
            baseY = hf * 0.942f,
            treeW = 56f * density,
            treeH = 82f * density
        )
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val animating = shouldAnimate()
        if (animating) {
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs > 0L) {
                val dt = ((now - lastFrameMs) / 1000f).coerceIn(0f, 0.05f)
                animTimeSec += dt
            }
            lastFrameMs = now
        }

        // 1. Cached static winter scene (sky, pines, snowdrifts, house shells, tree & gifts)
        val cached = staticSceneBitmap
        if (cached != null && !cached.isRecycled) {
            canvas.drawBitmap(cached, 0f, 0f, null)
        } else {
            drawStaticScene(canvas, w, h)
        }

        // 2. Twinkling stars
        for (i in stars.indices) {
            val s = stars[i]
            val pulse = 0.55f + 0.45f * sin(animTimeSec * s.speed + s.phase)
            val alpha = (s.baseAlpha * pulse * 255f).toInt().coerceIn(0, 255)
            val sx = s.xFrac * w
            val sy = s.yFrac * h
            starPaint.alpha = alpha
            canvas.drawCircle(sx, sy, s.radiusPx, starPaint)

            if (s.isSparkle) {
                val arm = s.radiusPx * (2.1f + 0.6f * pulse)
                starSparklePaint.strokeWidth = 0.85f * density
                starSparklePaint.alpha = (alpha * 0.72f).toInt()
                canvas.drawLine(sx - arm, sy, sx + arm, sy, starSparklePaint)
                canvas.drawLine(sx, sy - arm, sx, sy + arm, starSparklePaint)
            }
        }

        // 3. Soft festive bokeh lights
        for (i in bokehOrbs.indices) {
            val b = bokehOrbs[i]
            val t = animTimeSec * b.speed + b.phase
            val bx = b.xFrac * w + sin(t) * b.driftX
            val by = b.yFrac * h + cos(t * 0.85f) * b.driftY
            val scale = b.radiusPx / bokehRadiusBase
            val alpha = ((b.baseAlpha * (0.78f + 0.22f * sin(t * 1.3f))) * 255f).toInt().coerceIn(0, 255)

            bokehPaint.shader = bokehShaders[b.colorIndex]
            bokehPaint.alpha = alpha
            canvas.save()
            canvas.translate(bx, by)
            canvas.scale(scale, scale)
            canvas.drawCircle(0f, 0f, bokehRadiusBase, bokehPaint)
            canvas.restore()
        }

        // 4. Periodic Santa sleigh flyby across upper starry sky
        drawFlyingSantaIfActive(canvas, w, h)

        // 5. Dynamic house smoke, glowing windows & porch lanterns
        drawCozyHouseDynamic(
            canvas = canvas,
            cx = w * 0.145f,
            baseY = h * 0.908f,
            houseW = 54f * density,
            houseH = 38f * density,
            roofH = 24f * density,
            chimneyOnRight = true,
            phaseOffset = 0f
        )
        drawCozyHouseDynamic(
            canvas = canvas,
            cx = w * 0.855f,
            baseY = h * 0.916f,
            houseW = 58f * density,
            houseH = 42f * density,
            roofH = 26f * density,
            chimneyOnRight = false,
            phaseOffset = 1.9f
        )

        // 6. Twinkling ornaments & glowing top star on Christmas tree
        drawChristmasTreeDynamic(
            canvas = canvas,
            cx = w * 0.61f,
            baseY = h * 0.942f,
            treeW = 56f * density,
            treeH = 82f * density
        )

        if (animating) {
            removeCallbacks(frameRunnable)
            postDelayed(frameRunnable, 18L)
        }
    }

    private fun drawDistantPine(canvas: Canvas, cx: Float, baseY: Float, w: Float, h: Float) {
        workPath.reset()
        workPath.moveTo(cx, baseY - h)
        workPath.lineTo(cx - w * 0.36f, baseY - h * 0.48f)
        workPath.lineTo(cx - w * 0.22f, baseY - h * 0.48f)
        workPath.lineTo(cx - w * 0.5f, baseY)
        workPath.lineTo(cx + w * 0.5f, baseY)
        workPath.lineTo(cx + w * 0.22f, baseY - h * 0.48f)
        workPath.lineTo(cx + w * 0.36f, baseY - h * 0.48f)
        workPath.close()
        canvas.drawPath(workPath, distantPinePaint)
    }

    private fun drawCozyHouseStatic(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        houseW: Float,
        houseH: Float,
        roofH: Float,
        chimneyOnRight: Boolean
    ) {
        val left = cx - houseW * 0.5f
        val right = cx + houseW * 0.5f
        val wallTop = baseY - houseH
        val peakY = wallTop - roofH

        // Chimney
        val chimW = houseW * 0.16f
        val chimX = if (chimneyOnRight) cx + houseW * 0.20f else cx - houseW * 0.34f
        val chimTop = peakY + roofH * 0.24f
        canvas.drawRect(chimX, chimTop, chimX + chimW, wallTop + 2f * density, houseSidePaint)

        // Main wall
        canvas.drawRect(left, wallTop, right, baseY, houseBodyPaint)

        // Gable roof fill
        workPath.reset()
        workPath.moveTo(left - 5f * density, wallTop + 1f * density)
        workPath.lineTo(cx, peakY)
        workPath.lineTo(right + 5f * density, wallTop + 1f * density)
        workPath.close()
        canvas.drawPath(workPath, houseSidePaint)

        // Snow cap on roof
        workPath2.reset()
        workPath2.moveTo(left - 6f * density, wallTop + 1.5f * density)
        workPath2.lineTo(cx, peakY)
        workPath2.lineTo(right + 6f * density, wallTop + 1.5f * density)
        canvas.drawPath(workPath2, roofSnowPaint)

        // Door
        val doorW = houseW * 0.22f
        val doorH = houseH * 0.42f
        workRect.set(cx - doorW * 0.5f, baseY - doorH, cx + doorW * 0.5f, baseY)
        canvas.drawRoundRect(workRect, 2.5f * density, 2.5f * density, doorPaint)
    }

    private fun drawCozyHouseDynamic(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        houseW: Float,
        houseH: Float,
        roofH: Float,
        chimneyOnRight: Boolean,
        phaseOffset: Float
    ) {
        val wallTop = baseY - houseH
        val peakY = wallTop - roofH
        val chimW = houseW * 0.16f
        val chimX = if (chimneyOnRight) cx + houseW * 0.20f else cx - houseW * 0.34f
        val chimTop = peakY + roofH * 0.24f

        for (p in 0 until 3) {
            val cycle = ((animTimeSec * 0.28f + p * 0.33f + phaseOffset * 0.15f) % 1f)
            val puffY = chimTop - (5f + cycle * 26f) * density
            val puffX = chimX + chimW * 0.5f + sin(cycle * 5f + phaseOffset) * 5f * density + cycle * 7f * density
            val puffR = (2.2f + cycle * 3.6f) * density
            smokePaint.alpha = ((1f - cycle) * 78f).toInt().coerceIn(0, 255)
            canvas.drawCircle(puffX, puffY, puffR, smokePaint)
        }

        val winW = houseW * 0.22f
        val winH = houseH * 0.30f
        val winY = wallTop + houseH * 0.28f
        drawGlowingWindow(canvas, cx - houseW * 0.26f, winY, winW, winH, phaseOffset)
        drawGlowingWindow(canvas, cx + houseW * 0.26f, winY, winW, winH, phaseOffset + 1.1f)

        val doorW = houseW * 0.22f
        val doorH = houseH * 0.42f
        val lanternAlpha = (180 + (55 * sin(animTimeSec * 2.1f + phaseOffset))).toInt().coerceIn(0, 255)
        windowPanePaint.alpha = lanternAlpha
        canvas.drawCircle(cx + doorW * 0.68f, baseY - doorH * 0.68f, 1.8f * density, windowPanePaint)
    }

    private fun drawGlowingWindow(
        canvas: Canvas,
        wx: Float,
        wy: Float,
        w: Float,
        h: Float,
        phase: Float
    ) {
        val pulse = 0.85f + 0.15f * sin(animTimeSec * 1.4f + phase)
        windowGlowPaint.alpha = (pulse * 185f).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(wx, wy + h * 0.5f)
        canvas.drawCircle(0f, 0f, windowGlowRadius, windowGlowPaint)
        canvas.restore()

        windowPanePaint.alpha = (pulse * 235f).toInt().coerceIn(0, 255)
        workRect.set(wx - w * 0.5f, wy, wx + w * 0.5f, wy + h)
        canvas.drawRoundRect(workRect, 1.5f * density, 1.5f * density, windowPanePaint)
        canvas.drawLine(wx, wy, wx, wy + h, windowFramePaint)
        canvas.drawLine(wx - w * 0.5f, wy + h * 0.5f, wx + w * 0.5f, wy + h * 0.5f, windowFramePaint)
    }

    private fun drawChristmasTreeStatic(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        treeW: Float,
        treeH: Float
    ) {
        // Trunk
        val trunkW = treeW * 0.14f
        val trunkH = treeH * 0.13f
        canvas.drawRect(cx - trunkW * 0.5f, baseY - trunkH, cx + trunkW * 0.5f, baseY, trunkPaint)

        // 3 evergreen tiers
        drawTreeTier(canvas, cx, baseY - trunkH * 0.85f, treeW, treeH * 0.42f, 0xD9134A38.toInt())
        drawTreeTier(canvas, cx, baseY - treeH * 0.34f, treeW * 0.78f, treeH * 0.36f, 0xE0185B45.toInt())
        drawTreeTier(canvas, cx, baseY - treeH * 0.58f, treeW * 0.54f, treeH * 0.34f, 0xE81D6B51.toInt())

        // Wrapped gifts under the tree
        drawGiftBox(canvas, cx - treeW * 0.34f, baseY + 1f * density, 12f * density, 9.5f * density, 0xE6E0435B.toInt(), 0xFFF4D06F.toInt())
        drawGiftBox(canvas, cx + treeW * 0.24f, baseY + 1.5f * density, 13.5f * density, 10.5f * density, 0xE63E8BFF.toInt(), 0xFFFFFFFF.toInt())
        drawGiftBox(canvas, cx - treeW * 0.05f, baseY + 2.5f * density, 10.5f * density, 8.5f * density, 0xE6F4B942.toInt(), 0xFFE63946.toInt())
    }

    private fun drawChristmasTreeDynamic(
        canvas: Canvas,
        cx: Float,
        baseY: Float,
        treeW: Float,
        treeH: Float
    ) {
        // Twinkling ornaments
        for (i in treeOrnaments.indices) {
            val o = treeOrnaments[i]
            val pulse = 0.65f + 0.35f * sin(animTimeSec * 2.5f + o.phase)
            ornamentPaint.color = o.color
            ornamentPaint.alpha = (180 + pulse * 75).toInt().coerceIn(0, 255)
            canvas.drawCircle(
                cx + o.dxFrac * treeW,
                baseY - o.dyFrac * treeH,
                2.5f * density,
                ornamentPaint
            )
        }

        // Top golden star + soft halo
        val starX = cx
        val starY = baseY - treeH * 0.94f
        val starPulse = 0.72f + 0.28f * sin(animTimeSec * 2.8f)
        starTopGlowPaint.alpha = (starPulse * 220f).toInt().coerceIn(0, 255)
        canvas.save()
        canvas.translate(starX, starY)
        canvas.drawCircle(0f, 0f, treeStarGlowRadius, starTopGlowPaint)
        canvas.restore()
        drawFivePointStar(canvas, starX, starY, 6.2f * density, 2.7f * density)
    }

    private fun drawTreeTier(
        canvas: Canvas,
        cx: Float,
        tierBottomY: Float,
        tierW: Float,
        tierH: Float,
        color: Int
    ) {
        treeLayerPaint.color = color
        workPath.reset()
        workPath.moveTo(cx, tierBottomY - tierH)
        workPath.lineTo(cx - tierW * 0.5f, tierBottomY)
        workPath.quadTo(cx, tierBottomY + 4f * density, cx + tierW * 0.5f, tierBottomY)
        workPath.close()
        canvas.drawPath(workPath, treeLayerPaint)

        workPath2.reset()
        workPath2.moveTo(cx - tierW * 0.48f, tierBottomY)
        workPath2.quadTo(cx, tierBottomY + 4f * density, cx + tierW * 0.48f, tierBottomY)
        canvas.drawPath(workPath2, treeSnowRimPaint)
    }

    private fun drawFivePointStar(canvas: Canvas, cx: Float, cy: Float, outerR: Float, innerR: Float) {
        workPath.reset()
        for (i in 0 until 10) {
            val r = if (i % 2 == 0) outerR else innerR
            val angle = (-PI / 2.0 + i * PI / 5.0).toFloat()
            val px = cx + cos(angle) * r
            val py = cy + sin(angle) * r
            if (i == 0) workPath.moveTo(px, py) else workPath.lineTo(px, py)
        }
        workPath.close()
        canvas.drawPath(workPath, starTopPaint)
    }

    private fun drawGiftBox(
        canvas: Canvas,
        cx: Float,
        bottomY: Float,
        boxW: Float,
        boxH: Float,
        boxColor: Int,
        ribbonColor: Int
    ) {
        val left = cx - boxW * 0.5f
        val top = bottomY - boxH
        val right = cx + boxW * 0.5f
        giftBoxPaint.color = boxColor
        workRect.set(left, top, right, bottomY)
        canvas.drawRoundRect(workRect, 1.8f * density, 1.8f * density, giftBoxPaint)

        giftRibbonPaint.color = ribbonColor
        canvas.drawLine(cx, top, cx, bottomY, giftRibbonPaint)
        canvas.drawLine(left, top + boxH * 0.48f, right, top + boxH * 0.48f, giftRibbonPaint)
        canvas.drawCircle(cx - 2.1f * density, top - 1.1f * density, 1.4f * density, giftRibbonPaint)
        canvas.drawCircle(cx + 2.1f * density, top - 1.1f * density, 1.4f * density, giftRibbonPaint)
    }

    private fun drawFlyingSantaIfActive(canvas: Canvas, w: Float, h: Float) {
        val cycleSec = 24f
        val flightSec = 9.5f
        // Offset by +21s so the first flyby begins ~3s after launch
        val phaseInCycle = (animTimeSec + 21f) % cycleSec
        if (phaseInCycle > flightSec) return

        val u = (phaseInCycle / flightSec).coerceIn(0f, 1f)
        val x = (-0.28f + u * 1.56f) * w
        val baseSkyY = h * 0.185f - sin(u * PI.toFloat()) * (h * 0.048f) + sin(u * 4f * PI.toFloat()) * 4.5f * density
        val tilt = -5.5f * cos(u * PI.toFloat())
        val fadeEdge = when {
            u < 0.08f -> u / 0.08f
            u > 0.90f -> (1f - u) / 0.10f
            else -> 1f
        }.coerceIn(0f, 1f)
        val sceneAlpha = (fadeEdge * 255f).toInt().coerceIn(0, 255)

        // Magical golden stardust trail streaming behind the sleigh
        for (i in 1..16) {
            val trailX = x - (20f + i * 7.5f) * density
            val trailY = baseSkyY + 6f * density + sin(animTimeSec * 4.5f + i * 0.65f) * 4.2f * density
            val frac = 1f - i / 17f
            val twinkle = 0.55f + 0.45f * sin(animTimeSec * 7.5f + i * 1.2f)
            santaTrailPaint.alpha = (fadeEdge * frac * twinkle * 230f).toInt().coerceIn(0, 255)
            canvas.drawCircle(trailX, trailY, (1.1f + frac * 1.8f) * density, santaTrailPaint)
        }

        canvas.save()
        canvas.translate(x, baseSkyY)
        canvas.rotate(tilt)

        val d = density
        val gallop = sin(animTimeSec * 9.5f)

        // 1. Far-side reindeer pair (drawn behind the reins and near pair for depth)
        drawReindeer(canvas, rx = 44f * d, ry = 1.5f * d, legPhase = gallop + 0.7f, isFarSide = true, hasRedNose = false, sceneAlpha = sceneAlpha)
        drawReindeer(canvas, rx = 74f * d, ry = -2.5f * d, legPhase = -gallop + 0.4f, isFarSide = true, hasRedNose = false, sceneAlpha = sceneAlpha)

        // 2. Golden reins linking Santa's hands to all 4 reindeer
        santaReinPaint.alpha = (sceneAlpha * 0.85f).toInt()
        workPath.reset()
        workPath.moveTo(6f * d, 0f)
        workPath.quadTo(25f * d, 4.5f * d, 47f * d, -2f * d)
        workPath.moveTo(6f * d, 0f)
        workPath.quadTo(40f * d, 3.5f * d, 77f * d, -5.5f * d)
        workPath.moveTo(6f * d, 0f)
        workPath.quadTo(52f * d, 5.5f * d, 95f * d, -2f * d)
        canvas.drawPath(workPath, santaReinPaint)

        // 3. Gift sack & colorful presents inside the sleigh
        santaSackPaint.alpha = sceneAlpha
        canvas.drawCircle(-13f * d, 1.5f * d, 7.2f * d, santaSackPaint)
        giftBoxPaint.color = 0xFF52E5A8.toInt()
        giftBoxPaint.alpha = sceneAlpha
        workRect.set(-18.5f * d, -7.5f * d, -12.5f * d, -1.5f * d)
        canvas.drawRoundRect(workRect, 1.2f * d, 1.2f * d, giftBoxPaint)
        giftBoxPaint.color = 0xFF64DFDF.toInt()
        giftBoxPaint.alpha = sceneAlpha
        workRect.set(-12f * d, -8.5f * d, -7.5f * d, -2.5f * d)
        canvas.drawRoundRect(workRect, 1.2f * d, 1.2f * d, giftBoxPaint)

        // 4. Santa Claus (torso, fur trim, belt + gold buckle, waving arm, rosy face, beard & hat)
        santaRedPaint.alpha = sceneAlpha
        santaWhitePaint.alpha = sceneAlpha
        santaSkinPaint.alpha = sceneAlpha
        santaBeltPaint.alpha = sceneAlpha
        santaGoldPaint.alpha = sceneAlpha

        // Torso
        workRect.set(-6.5f * d, -4.5f * d, 5.5f * d, 6.5f * d)
        canvas.drawRoundRect(workRect, 3.5f * d, 3.5f * d, santaRedPaint)
        // Black belt & gold buckle
        canvas.drawRect(-6.2f * d, 1.8f * d, 5.2f * d, 3.8f * d, santaBeltPaint)
        canvas.drawRect(0.2f * d, 1.4f * d, 3.2f * d, 4.2f * d, santaGoldPaint)
        // Waving arm + mitten
        deerLegPaint.color = 0xFFE63946.toInt()
        deerLegPaint.alpha = sceneAlpha
        canvas.drawLine(-2.5f * d, -2f * d, -7.5f * d, -8f * d, deerLegPaint)
        canvas.drawCircle(-7.8f * d, -8.3f * d, 1.7f * d, santaWhitePaint)
        // Rein arm
        canvas.drawLine(3f * d, -1.5f * d, 6.5f * d, 0.2f * d, deerLegPaint)
        canvas.drawCircle(6.8f * d, 0.3f * d, 1.4f * d, santaWhitePaint)

        // Head & rosy face
        canvas.drawCircle(0f, -8.2f * d, 3.6f * d, santaSkinPaint)
        // Fluffy white beard & mustache
        workPath.reset()
        workPath.moveTo(-3.4f * d, -7.6f * d)
        workPath.quadTo(0f, -1.5f * d, 4.2f * d, -6.5f * d)
        workPath.quadTo(1.5f * d, -9.2f * d, -3.4f * d, -7.6f * d)
        workPath.close()
        canvas.drawPath(workPath, santaWhitePaint)

        // Santa red hat + white fur cuff + pom-pom
        workPath.reset()
        workPath.moveTo(-3.6f * d, -10.5f * d)
        workPath.quadTo(-4.5f * d, -16.8f * d, -8.5f * d, -14.2f * d)
        workPath.quadTo(-2.5f * d, -13.2f * d, 3.3f * d, -10.5f * d)
        workPath.close()
        canvas.drawPath(workPath, santaRedPaint)
        workRect.set(-4.1f * d, -11.4f * d, 3.7f * d, -9.3f * d)
        canvas.drawRoundRect(workRect, 1.1f * d, 1.1f * d, santaWhitePaint)
        canvas.drawCircle(-8.8f * d, -14.0f * d, 1.6f * d, santaWhitePaint)

        // 5. Ornate crimson-and-gold sleigh + curved runners
        santaSleighBodyPaint.alpha = sceneAlpha
        santaSleighTrimPaint.alpha = sceneAlpha
        santaRunnerPaint.alpha = sceneAlpha

        // Runner struts & curled golden runner
        canvas.drawLine(-16f * d, 10f * d, -14f * d, 14.5f * d, santaSleighTrimPaint)
        canvas.drawLine(6f * d, 10f * d, 8f * d, 14.5f * d, santaSleighTrimPaint)
        workPath2.reset()
        workPath2.moveTo(-25f * d, 14.5f * d)
        workPath2.lineTo(14f * d, 14.5f * d)
        workPath2.cubicTo(21f * d, 14.5f * d, 25f * d, 9.5f * d, 21f * d, 6.5f * d)
        canvas.drawPath(workPath2, santaRunnerPaint)

        // Sleigh body
        workPath.reset()
        workPath.moveTo(-24f * d, 0.5f * d)
        workPath.quadTo(-22f * d, 11.5f * d, -5f * d, 11.5f * d)
        workPath.lineTo(12f * d, 11.5f * d)
        workPath.cubicTo(18f * d, 11.5f * d, 20f * d, 4f * d, 16.5f * d, 1.5f * d)
        workPath.quadTo(12f * d, 4.5f * d, 5f * d, 4.5f * d)
        workPath.lineTo(-13f * d, 4.5f * d)
        workPath.quadTo(-19f * d, -2f * d, -24f * d, 0.5f * d)
        workPath.close()
        canvas.drawPath(workPath, santaSleighBodyPaint)

        // Gold top scroll trim on sleigh
        workPath2.reset()
        workPath2.moveTo(-24f * d, 0.5f * d)
        workPath2.quadTo(-19f * d, -2f * d, -13f * d, 4.5f * d)
        workPath2.lineTo(5f * d, 4.5f * d)
        workPath2.quadTo(12f * d, 4.5f * d, 16.5f * d, 1.5f * d)
        canvas.drawPath(workPath2, santaSleighTrimPaint)

        // 6. Near-side reindeer pair (with Rudolph leading in front!)
        drawReindeer(canvas, rx = 52f * d, ry = 4.5f * d, legPhase = -gallop, isFarSide = false, hasRedNose = false, sceneAlpha = sceneAlpha)
        drawReindeer(canvas, rx = 86f * d, ry = 1.5f * d, legPhase = gallop, isFarSide = false, hasRedNose = true, sceneAlpha = sceneAlpha)

        canvas.restore()
    }

    private fun drawReindeer(
        canvas: Canvas,
        rx: Float,
        ry: Float,
        legPhase: Float,
        isFarSide: Boolean,
        hasRedNose: Boolean,
        sceneAlpha: Int
    ) {
        val d = density
        val coatColor = if (isFarSide) 0xFFA66E3F.toInt() else 0xFFC98A54.toInt()
        val deerAlpha = if (isFarSide) (sceneAlpha * 0.88f).toInt() else sceneAlpha

        deerCoatPaint.color = coatColor
        deerCoatPaint.alpha = deerAlpha
        deerLegPaint.color = coatColor
        deerLegPaint.alpha = deerAlpha
        deerCreamPaint.alpha = deerAlpha
        deerAntlerPaint.alpha = deerAlpha
        deerHoofPaint.alpha = deerAlpha
        santaRedPaint.alpha = deerAlpha
        santaGoldPaint.alpha = deerAlpha

        // Back legs (drawn slightly before torso for clean overlap)
        val frontReach = legPhase * 4.2f * d
        val hindKick = legPhase * 4.5f * d

        // Far hind leg + hoof
        drawDeerLeg(canvas, rx - 6.5f * d, ry + 2.5f * d, rx - 11.5f * d - hindKick, ry + 10.5f * d)
        // Far front leg + hoof
        drawDeerLeg(canvas, rx + 5.5f * d, ry + 2.2f * d, rx + 11.5f * d + frontReach, ry + 8.5f * d)

        // Sculpted deer torso
        workPath.reset()
        workPath.moveTo(rx - 9.5f * d, ry + 0.5f * d)
        workPath.quadTo(rx - 3f * d, ry - 4.5f * d, rx + 6.5f * d, ry - 3.2f * d)
        workPath.quadTo(rx + 10.5f * d, ry - 1.5f * d, rx + 9f * d, ry + 3.2f * d)
        workPath.quadTo(rx + 1f * d, ry + 5.2f * d, rx - 7.5f * d, ry + 3.8f * d)
        workPath.quadTo(rx - 10.5f * d, ry + 2.5f * d, rx - 9.5f * d, ry + 0.5f * d)
        workPath.close()
        canvas.drawPath(workPath, deerCoatPaint)

        // Cream belly & tail highlight
        workRect.set(rx - 4.5f * d, ry + 1.5f * d, rx + 4.5f * d, ry + 4.4f * d)
        canvas.drawOval(workRect, deerCreamPaint)
        canvas.drawCircle(rx - 10.2f * d, ry - 0.5f * d, 1.8f * d, deerCreamPaint)

        // Arched neck & deer head with muzzle + pointed ear
        workPath.reset()
        workPath.moveTo(rx + 5f * d, ry - 2.2f * d)
        workPath.quadTo(rx + 8.5f * d, ry - 6.5f * d, rx + 11.2f * d, ry - 10.2f * d)
        workPath.lineTo(rx + 16.5f * d, ry - 8.4f * d) // muzzle tip
        workPath.lineTo(rx + 15.6f * d, ry - 6.4f * d)
        workPath.lineTo(rx + 11.5f * d, ry - 6.0f * d)
        workPath.quadTo(rx + 10.2f * d, ry - 1.5f * d, rx + 8.5f * d, ry + 2.0f * d)
        workPath.close()
        canvas.drawPath(workPath, deerCoatPaint)

        // Pointed ear
        workPath.reset()
        workPath.moveTo(rx + 10.0f * d, ry - 9.5f * d)
        workPath.lineTo(rx + 8.2f * d, ry - 13.0f * d)
        workPath.lineTo(rx + 11.5f * d, ry - 10.6f * d)
        workPath.close()
        canvas.drawPath(workPath, deerCoatPaint)

        // Festive red harness collar + golden jingle bell
        deerLegPaint.color = 0xFFE63946.toInt()
        deerLegPaint.alpha = deerAlpha
        canvas.drawLine(rx + 6.8f * d, ry - 3.6f * d, rx + 9.2f * d, ry + 1.8f * d, deerLegPaint)
        canvas.drawCircle(rx + 9.8f * d, ry + 2.3f * d, 1.5f * d, santaGoldPaint)
        deerLegPaint.color = coatColor
        deerLegPaint.alpha = deerAlpha

        // Branching moonlight-lit antlers (main sweep + tines)
        workPath.reset()
        workPath.moveTo(rx + 11.2f * d, ry - 10.0f * d)
        workPath.quadTo(rx + 9.5f * d, ry - 15.5f * d, rx + 6.5f * d, ry - 17.8f * d)
        workPath.moveTo(rx + 9.8f * d, ry - 13.2f * d)
        workPath.lineTo(rx + 12.6f * d, ry - 15.6f * d)
        workPath.moveTo(rx + 8.4f * d, ry - 15.6f * d)
        workPath.lineTo(rx + 10.6f * d, ry - 18.0f * d)
        canvas.drawPath(workPath, deerAntlerPaint)

        // Near hind & front leaping legs + hooves
        drawDeerLeg(canvas, rx - 5.2f * d, ry + 3.0f * d, rx - 9.2f * d + hindKick * 0.7f, ry + 11.5f * d)
        drawDeerLeg(canvas, rx + 6.8f * d, ry + 2.5f * d, rx + 13.8f * d - frontReach * 0.7f, ry + 9.2f * d)

        if (hasRedNose) {
            rudolphNoseGlowPaint.alpha = sceneAlpha
            rudolphNosePaint.alpha = sceneAlpha
            canvas.save()
            canvas.translate(rx + 16.8f * d, ry - 8.1f * d)
            canvas.drawCircle(0f, 0f, rudolphNoseGlowRadius, rudolphNoseGlowPaint)
            canvas.restore()
            canvas.drawCircle(rx + 16.8f * d, ry - 8.1f * d, 1.9f * d, rudolphNosePaint)
        }
    }

    private fun drawDeerLeg(canvas: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        val midX = (x0 + x1) * 0.5f + 1.2f * density
        val midY = (y0 + y1) * 0.5f - 1.0f * density
        workPath.reset()
        workPath.moveTo(x0, y0)
        workPath.lineTo(midX, midY)
        workPath.lineTo(x1, y1)
        canvas.drawPath(workPath, deerLegPaint)
        canvas.drawCircle(x1, y1, 1.15f * density, deerHoofPaint)
    }
}
