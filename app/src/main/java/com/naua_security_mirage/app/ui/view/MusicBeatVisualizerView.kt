package com.naua_security_mirage.app.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.audiofx.Visualizer
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Calm, translucent 3-layer silk/aurora circular wave visualizer matching the active theme.
 *
 * - Connected (any theme): deep teal -> luminous emerald -> soft mint.
 * - New Year (disconnected): warm amber -> champagne gold -> soft ivory-gold.
 * - Dark (disconnected): indigo-blue -> soft sky cyan -> pale ice cyan.
 * - Keeps normalized FFT beat detection, silence gate, instant AudioPlaybackCallback
 *   start/stop, subtle orb bass breathing, and zero per-frame allocations.
 */
class MusicBeatVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    var onBeatScale: ((Float) -> Unit)? = null

    private val bandCount = MusicBeatMath.DEFAULT_BAND_COUNT
    private val analyzer = BeatSpectrumAnalyzer(bandCount)
    private val targetBands = FloatArray(bandCount)
    private val layerBands = Array(LAYER_COUNT) { FloatArray(bandCount) }
    private val layerPaths = Array(LAYER_COUNT) { Path() }
    private val layerX = FloatArray(bandCount)
    private val layerY = FloatArray(bandCount)
    private val baseAngles = DoubleArray(bandCount) { it * (Math.PI * 2.0 / bandCount) - Math.PI / 2.0 }

    // 3 calm silk layers: outermost (0) trails longest; inner (2) traces crisp crests.
    private val layerAmpScales = floatArrayOf(1.00f, 0.80f, 0.62f)
    private val layerAttacks = floatArrayOf(0.36f, 0.46f, 0.58f)
    private val layerDecays = floatArrayOf(0.11f, 0.16f, 0.22f)
    private val layerFillAlphas = intArrayOf(28, 44, 30)
    private val layerGlowAlphas = intArrayOf(42, 64, 80)
    private val layerGlowWidthsDp = floatArrayOf(4.5f, 3.6f, 3.0f)
    private val layerCoreAlphas = intArrayOf(95, 145, 215)
    private val layerCoreWidthsDp = floatArrayOf(1.2f, 1.5f, 1.8f)

    // Pre-allocated subtle floating dust/star particle pool (zero allocations per frame)
    private val pAngle = FloatArray(PARTICLE_COUNT)
    private val pProgress = FloatArray(PARTICLE_COUNT)
    private val pSpeed = FloatArray(PARTICLE_COUNT)
    private val pSize = FloatArray(PARTICLE_COUNT)
    private val pColorIdx = IntArray(PARTICLE_COUNT)
    private val particleRng = Random(42)

    private var smoothBass = 0f
    private var targetBass = 0f
    private var smoothKick = 0f
    private var targetKick = 0f
    private var lastFrameMs = 0L

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val layerFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val layerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val layerCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val particleGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private var visualizer: Visualizer? = null
    private var playbackCallback: Any? = null
    private var usingFallbackBeat = false
    private var musicActive = false
    private var featureEnabled = false
    private var foregroundActive = false
    private var isNewYear = false
    private var isConnected = false
    private var animRunning = false
    private var startTimeMs = SystemClock.uptimeMillis()
    private var lastAudioEnergyMs = 0L
    private var lastEmittedScale = 1.0f

    private val density = resources.displayMetrics.density
    private var innerRadiusOffsetPx = 94f * density

    init {
        for (i in 0 until PARTICLE_COUNT) {
            respawnParticle(i, randomProgress = true)
        }
    }

    private fun respawnParticle(index: Int, randomProgress: Boolean = false) {
        pAngle[index] = particleRng.nextFloat() * (Math.PI.toFloat() * 2f)
        pProgress[index] = if (randomProgress) particleRng.nextFloat() else 0f
        pSpeed[index] = 0.18f + particleRng.nextFloat() * 0.28f
        pSize[index] = (0.9f + particleRng.nextFloat() * 0.9f) * density
        pColorIdx[index] = particleRng.nextInt(3)
    }

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!featureEnabled || !foregroundActive) return
            evaluatePlaybackState()
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!featureEnabled || !foregroundActive) {
                animRunning = false
                emitBeatScale(1.0f)
                return
            }

            val nowMs = SystemClock.uptimeMillis()
            val dtSec = ((nowMs - lastFrameMs).coerceIn(8L, 48L)) / 1000f
            lastFrameMs = nowMs

            if (musicActive && usingFallbackBeat) {
                val t = (nowMs - startTimeMs) / 1000f
                val (fbBands, fbBass) = MusicBeatMath.organicFallbackBands(t, bandCount)
                System.arraycopy(fbBands, 0, targetBands, 0, bandCount)
                targetBass = fbBass
                targetKick = (fbBass - smoothBass).coerceAtLeast(0f) * 1.5f
                lastAudioEnergyMs = nowMs
            } else if (!usingFallbackBeat && visualizer != null) {
                if (nowMs - lastAudioEnergyMs > SILENCE_HOLD_MS) {
                    targetBands.fill(0f)
                    targetBass = 0f
                    targetKick = 0f
                }
            }

            // Independent per-layer smoothing for gliding silk ribbon feel
            for (l in 0 until LAYER_COUNT) {
                MusicBeatMath.smoothAsymmetric(
                    layerBands[l],
                    targetBands,
                    attack = layerAttacks[l],
                    decay = layerDecays[l]
                )
            }
            smoothBass += (targetBass - smoothBass) * if (targetBass > smoothBass) 0.50f else 0.15f
            smoothKick += (targetKick - smoothKick) * if (targetKick > smoothKick) 0.58f else 0.14f

            val activeMedia = musicActive && (usingFallbackBeat || (nowMs - lastAudioEnergyMs) <= SILENCE_HOLD_MS)
            val hasEnergy = activeMedia ||
                smoothBass > 0.008f ||
                smoothKick > 0.008f ||
                anyAbove(layerBands[0], 0.008f) ||
                anyAbove(layerBands[LAYER_COUNT - 1], 0.008f)

            if (hasEnergy) {
                // Gentle radial star/dust drift accelerated softly by bass
                val speedBoost = 1f + smoothBass * 2.2f + smoothKick * 1.6f
                for (i in 0 until PARTICLE_COUNT) {
                    pProgress[i] += pSpeed[i] * speedBoost * dtSec
                    if (pProgress[i] >= 1f) {
                        if (activeMedia || smoothBass > 0.08f) {
                            respawnParticle(i, randomProgress = false)
                        } else {
                            pProgress[i] = 1f
                        }
                    }
                }
                val beatScale = 1.0f + (smoothBass * 0.030f + smoothKick * 0.018f).coerceAtMost(0.048f)
                emitBeatScale(beatScale)

                if (visibility != VISIBLE) visibility = VISIBLE
                invalidate()
                handler.postDelayed(this, FRAME_INTERVAL_MS)
            } else {
                for (l in 0 until LAYER_COUNT) layerBands[l].fill(0f)
                smoothBass = 0f
                smoothKick = 0f
                emitBeatScale(1.0f)
                animRunning = false
                visibility = GONE
            }
        }
    }

    private fun emitBeatScale(scale: Float) {
        if (kotlin.math.abs(scale - lastEmittedScale) > 0.001f) {
            lastEmittedScale = scale
            onBeatScale?.invoke(scale)
        }
    }

    private fun anyAbove(arr: FloatArray, threshold: Float): Boolean {
        for (v in arr) {
            if (v > threshold) return true
        }
        return false
    }

    fun setInnerButtonDiameterPx(diameterPx: Float) {
        if (diameterPx > 0f) {
            innerRadiusOffsetPx = diameterPx * 0.5f + 3f * density
            invalidate()
        }
    }

    fun configure(enabled: Boolean, isNewYear: Boolean, isConnected: Boolean) {
        this.isNewYear = isNewYear
        this.isConnected = isConnected
        if (this.featureEnabled != enabled) {
            this.featureEnabled = enabled
            syncEngine()
        } else if (enabled) {
            evaluatePlaybackState()
            invalidate()
        }
    }

    fun setForegroundActive(active: Boolean) {
        if (this.foregroundActive != active) {
            this.foregroundActive = active
            syncEngine()
        } else if (active && featureEnabled) {
            evaluatePlaybackState()
        }
    }

    private fun evaluatePlaybackState() {
        val nowMusic = try {
            audioManager?.isMusicActive == true
        } catch (_: Throwable) {
            false
        }
        if (nowMusic != musicActive) {
            musicActive = nowMusic
            if (musicActive) {
                lastAudioEnergyMs = SystemClock.uptimeMillis()
                attachVisualizer()
                startAnimLoop()
            } else {
                releaseVisualizer()
                analyzer.reset()
                targetBands.fill(0f)
                targetBass = 0f
                targetKick = 0f
            }
        } else if (musicActive && visualizer == null && !usingFallbackBeat) {
            attachVisualizer()
            startAnimLoop()
        }
    }

    private fun syncEngine() {
        handler.removeCallbacks(pollRunnable)
        unregisterPlaybackCallback()
        if (!featureEnabled || !foregroundActive) {
            musicActive = false
            releaseVisualizer()
            analyzer.reset()
            targetBands.fill(0f)
            targetBass = 0f
            targetKick = 0f
            for (l in 0 until LAYER_COUNT) layerBands[l].fill(0f)
            smoothBass = 0f
            smoothKick = 0f
            handler.removeCallbacks(frameRunnable)
            animRunning = false
            emitBeatScale(1.0f)
            visibility = GONE
            return
        }
        startTimeMs = SystemClock.uptimeMillis()
        lastFrameMs = startTimeMs
        registerPlaybackCallback()
        evaluatePlaybackState()
        handler.postDelayed(pollRunnable, POLL_INTERVAL_MS)
    }

    private fun registerPlaybackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || audioManager == null) return
        try {
            val cb = AudioPlaybackWatcher { active ->
                handler.post {
                    if (!featureEnabled || !foregroundActive) return@post
                    if (active) {
                        if (!musicActive) {
                            musicActive = true
                            lastAudioEnergyMs = SystemClock.uptimeMillis()
                            attachVisualizer()
                        }
                        startAnimLoop()
                    } else {
                        evaluatePlaybackState()
                    }
                }
            }
            audioManager.registerAudioPlaybackCallback(cb, handler)
            playbackCallback = cb
        } catch (_: Throwable) {
        }
    }

    private fun unregisterPlaybackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || audioManager == null) return
        val cb = playbackCallback as? AudioManager.AudioPlaybackCallback ?: return
        try {
            audioManager.unregisterAudioPlaybackCallback(cb)
        } catch (_: Throwable) {
        }
        playbackCallback = null
    }

    @RequiresApi(Build.VERSION_CODES.O)
    private class AudioPlaybackWatcher(
        private val onPlaybackChanged: (Boolean) -> Unit
    ) : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>?) {
            onPlaybackChanged(!configs.isNullOrEmpty())
        }
    }

    private fun startAnimLoop() {
        if (visibility != VISIBLE) visibility = VISIBLE
        if (!animRunning) {
            animRunning = true
            lastFrameMs = SystemClock.uptimeMillis()
            handler.removeCallbacks(frameRunnable)
            handler.post(frameRunnable)
        }
    }

    private fun attachVisualizer() {
        releaseVisualizer()
        usingFallbackBeat = false
        analyzer.reset()
        try {
            val range = Visualizer.getCaptureSizeRange()
            val minSize = range.firstOrNull() ?: 128
            val maxSize = range.lastOrNull() ?: 1024
            val captureSize = 512.coerceIn(minSize, maxSize)
            val vis = Visualizer(0).apply {
                this.captureSize = captureSize
                runCatching { scalingMode = Visualizer.SCALING_MODE_NORMALIZED }
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            // Unused: wave uses normalized FFT bins only.
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft == null || !featureEnabled || !foregroundActive) return
                            val result = analyzer.analyze(fft)
                            if (result.isSilent) return
                            lastAudioEnergyMs = SystemClock.uptimeMillis()
                            System.arraycopy(
                                result.bands,
                                0,
                                targetBands,
                                0,
                                minOf(result.bands.size, targetBands.size)
                            )
                            targetBass = result.bass
                            targetKick = result.kick
                            if (!animRunning) {
                                handler.post {
                                    if (featureEnabled && foregroundActive) startAnimLoop()
                                }
                            }
                        }
                    },
                    Visualizer.getMaxCaptureRate(),
                    false,
                    true
                )
                enabled = true
            }
            visualizer = vis
        } catch (_: Throwable) {
            usingFallbackBeat = true
        }
    }

    private fun releaseVisualizer() {
        try {
            visualizer?.enabled = false
            visualizer?.release()
        } catch (_: Throwable) {
        }
        visualizer = null
        usingFallbackBeat = false
    }

    /**
     * Calm 3-color palette matching the active theme & VPN connection state.
     * Index 0 = outer whisper, 1 = mid silk, 2 = inner luminous crest.
     */
    private fun themePalette(): IntArray = when {
        isConnected -> intArrayOf(
            0xFF0D9488.toInt(), // Deep Teal
            0xFF34D399.toInt(), // Luminous Emerald
            0xFFA7F3D0.toInt()  // Soft Mint
        )
        isNewYear -> intArrayOf(
            0xFFB47B2B.toInt(), // Warm Deep Amber
            0xFFF2CA6B.toInt(), // Champagne Gold
            0xFFFFF3D1.toInt()  // Soft Warm Ivory-Gold
        )
        else -> intArrayOf(
            0xFF3B82F6.toInt(), // Deep Indigo-Blue
            0xFF38BDF8.toInt(), // Soft Sky Cyan
            0xFFBAE6FD.toInt()  // Pale Ice Cyan
        )
    }

    private fun buildSmoothClosedWavePath(
        xs: FloatArray,
        ys: FloatArray,
        outPath: Path
    ) {
        val n = xs.size
        outPath.reset()
        if (n < 3) return
        val startMidX = (xs[n - 1] + xs[0]) * 0.5f
        val startMidY = (ys[n - 1] + ys[0]) * 0.5f
        outPath.moveTo(startMidX, startMidY)
        for (i in 0 until n) {
            val next = (i + 1) % n
            val midX = (xs[i] + xs[next]) * 0.5f
            val midY = (ys[i] + ys[next]) * 0.5f
            outPath.quadTo(xs[i], ys[i], midX, midY)
        }
        outPath.close()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = minOf(w, h) * 0.5f
        val baseR = innerRadiusOffsetPx.coerceIn(maxR * 0.56f, maxR * 0.74f)
        val maxAmp = (maxR - baseR - 3f * density).coerceAtLeast(10f * density)

        val colors = themePalette()
        val tSec = (SystemClock.uptimeMillis() - startTimeMs) * 0.001f

        // 1. Soft theme-matched ambient aura behind the orb
        val auraAlpha = ((0.10f + smoothBass * 0.16f + smoothKick * 0.08f) * 255).toInt().coerceIn(0, 88)
        val auraMidAlpha = ((0.04f + smoothBass * 0.09f) * 255).toInt().coerceIn(0, 48)
        auraPaint.shader = RadialGradient(
            cx,
            cy,
            maxR,
            intArrayOf(
                ColorUtils.setAlphaComponent(colors[1], auraAlpha),
                ColorUtils.setAlphaComponent(colors[0], auraMidAlpha),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.46f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxR, auraPaint)

        // 2. Subtle floating theme-tinted star/dust particles
        val particleVisibility = (0.28f + smoothBass * 0.55f).coerceIn(0f, 0.85f)
        for (i in 0 until PARTICLE_COUNT) {
            val prog = pProgress[i]
            if (prog >= 1f) continue
            val r = baseR + prog * (maxR - baseR - 3f * density)
            val px = cx + cos(pAngle[i]) * r
            val py = cy + sin(pAngle[i]) * r
            val fade = sin(prog * Math.PI.toFloat()).coerceIn(0f, 1f) * particleVisibility
            val pCol = colors[pColorIdx[i]]

            particleGlowPaint.color = ColorUtils.setAlphaComponent(pCol, (fade * 48f).toInt().coerceIn(0, 80))
            canvas.drawCircle(px, py, pSize[i] * 2.1f, particleGlowPaint)

            particlePaint.color = ColorUtils.setAlphaComponent(pCol, (fade * 150f).toInt().coerceIn(0, 150))
            canvas.drawCircle(px, py, pSize[i], particlePaint)
        }

        // 3. Calm translucent 3-layer silk waves gliding gently past each other
        val phase0 = sin(tSec * 0.55f) * 0.16
        val phase2 = -sin(tSec * 0.48f) * 0.14
        val kickLift = (smoothBass * 0.06f + smoothKick * 0.04f) * maxAmp
        val clampR = maxR - 3f * density

        for (l in 0 until LAYER_COUNT) {
            val bands = layerBands[l]
            val scale = layerAmpScales[l]
            val phaseOffset = when (l) {
                0 -> phase0
                2 -> phase2
                else -> 0.0
            }
            for (i in 0 until bandCount) {
                val shaped = bands[i].pow(1.30f)
                val r = (baseR + 1.5f * density + shaped * maxAmp * scale + kickLift * scale)
                    .coerceAtMost(clampR)
                val angle = baseAngles[i] + phaseOffset
                layerX[i] = cx + cos(angle).toFloat() * r
                layerY[i] = cy + sin(angle).toFloat() * r
            }
            val path = layerPaths[l]
            buildSmoothClosedWavePath(layerX, layerY, path)

            val layerColor = colors[l]

            // Translucent fill wash
            layerFillPaint.color = ColorUtils.setAlphaComponent(layerColor, layerFillAlphas[l])
            canvas.drawPath(path, layerFillPaint)

            // Soft wide glow stroke
            layerGlowPaint.color = ColorUtils.setAlphaComponent(
                layerColor,
                (layerGlowAlphas[l] + smoothBass * 28f).toInt().coerceIn(0, 125)
            )
            layerGlowPaint.strokeWidth = layerGlowWidthsDp[l] * density
            canvas.drawPath(path, layerGlowPaint)

            // Delicate crisp contour stroke
            layerCorePaint.color = ColorUtils.setAlphaComponent(
                layerColor,
                (layerCoreAlphas[l] + smoothBass * 22f).toInt().coerceIn(0, 240)
            )
            layerCorePaint.strokeWidth = layerCoreWidthsDp[l] * density
            canvas.drawPath(path, layerCorePaint)
        }
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(pollRunnable)
        handler.removeCallbacks(frameRunnable)
        unregisterPlaybackCallback()
        releaseVisualizer()
        animRunning = false
        emitBeatScale(1.0f)
        super.onDetachedFromWindow()
    }

    companion object {
        private const val LAYER_COUNT = 3
        private const val PARTICLE_COUNT = 18
        private const val POLL_INTERVAL_MS = 350L
        private const val FRAME_INTERVAL_MS = 16L
        private const val SILENCE_HOLD_MS = 450L
    }
}
