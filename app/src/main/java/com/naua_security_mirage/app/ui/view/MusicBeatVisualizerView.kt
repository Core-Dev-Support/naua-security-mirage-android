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
import kotlin.math.sin
import kotlin.random.Random

/**
 * Trap Nation-style 6-layer stacked circular audio visualizer (`DArzZ3RvejU` look).
 *
 * - 6 filled smooth mirrored spectrum wave layers behind the Connect button with
 *   independent attack/decay inertia so vivid colored layers trail behind a crisp
 *   pure-white foreground wave (violet -> electric blue -> cyan -> pink/emerald ->
 *   gold/mint -> white).
 * - 28 pre-allocated flying radial star/ember particles accelerating on bass & kick.
 * - Optional [onBeatScale] callback driving subtle center orb bass bounce.
 * - Reads ONLY FFT bins from Android `Visualizer(0)` (`SCALING_MODE_NORMALIZED`,
 *   `captureSize = 512`). Never records audio; sleeps completely when silent/paused.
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
    private val cosTable = FloatArray(bandCount) { MusicBeatMath.unitCircleCos(it, bandCount) }
    private val sinTable = FloatArray(bandCount) { MusicBeatMath.unitCircleSin(it, bandCount) }

    // Layer physics: outermost (0) trails longest & tallest; frontmost (5) snaps crisp white.
    private val layerAmpScales = floatArrayOf(1.00f, 0.88f, 0.77f, 0.66f, 0.55f, 0.45f)
    private val layerAttacks = floatArrayOf(0.42f, 0.48f, 0.52f, 0.56f, 0.62f, 0.72f)
    private val layerDecays = floatArrayOf(0.13f, 0.15f, 0.17f, 0.19f, 0.22f, 0.26f)

    // Pre-allocated radial particle pool (zero allocations per frame)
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
    private val layerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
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
        pSpeed[index] = 0.24f + particleRng.nextFloat() * 0.42f
        pSize[index] = (1.1f + particleRng.nextFloat() * 1.9f) * density
        pColorIdx[index] = particleRng.nextInt(4)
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
                targetKick = (fbBass - smoothBass).coerceAtLeast(0f) * 1.7f
                lastAudioEnergyMs = nowMs
            } else if (!usingFallbackBeat && visualizer != null) {
                if (nowMs - lastAudioEnergyMs > SILENCE_HOLD_MS) {
                    targetBands.fill(0f)
                    targetBass = 0f
                    targetKick = 0f
                }
            }

            // Independent per-layer smoothing (back layers trail behind front crisp white wave)
            for (l in 0 until LAYER_COUNT) {
                MusicBeatMath.smoothAsymmetric(
                    layerBands[l],
                    targetBands,
                    attack = layerAttacks[l],
                    decay = layerDecays[l]
                )
            }
            smoothBass += (targetBass - smoothBass) * if (targetBass > smoothBass) 0.58f else 0.16f
            smoothKick += (targetKick - smoothKick) * if (targetKick > smoothKick) 0.68f else 0.15f

            val activeMedia = musicActive && (usingFallbackBeat || (nowMs - lastAudioEnergyMs) <= SILENCE_HOLD_MS)
            val hasEnergy = activeMedia ||
                smoothBass > 0.008f ||
                smoothKick > 0.008f ||
                anyAbove(layerBands[0], 0.008f) ||
                anyAbove(layerBands[LAYER_COUNT - 1], 0.008f)

            if (hasEnergy) {
                // Advance radial star/ember particles faster on bass & kick hits
                val speedBoost = 1f + smoothBass * 3.4f + smoothKick * 2.8f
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
                val beatScale = 1.0f + (smoothBass * 0.052f + smoothKick * 0.032f).coerceAtMost(0.085f)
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
                            // Unused: Trap Nation visualizer uses normalized FFT bins only.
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
     * Returns Trap Nation 6-layer color stack from outermost (0) to frontmost white (5).
     */
    private fun layerColors(): IntArray = if (isConnected) {
        intArrayOf(
            0xFF7C3AED.toInt(), // Violet
            0xFF3B82F6.toInt(), // Electric Blue
            0xFF06B6D4.toInt(), // Bright Cyan
            0xFF10B981.toInt(), // Emerald (connected state)
            0xFF34D399.toInt(), // Mint
            0xFFFFFFFF.toInt()  // Crisp Pure White foreground crest
        )
    } else {
        intArrayOf(
            0xFF7C3AED.toInt(), // Vivid Violet
            0xFF3B82F6.toInt(), // Electric Blue
            0xFF06B6D4.toInt(), // Bright Cyan
            0xFFEC4899.toInt(), // Hot Pink / Magenta
            0xFFF59E0B.toInt(), // Warm Gold / Amber
            0xFFFFFFFF.toInt()  // Crisp Pure White foreground crest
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
        val maxAmp = (maxR - baseR - 2.5f * density).coerceAtLeast(10f * density)

        val colors = layerColors()
        val haloColor = if (isConnected) colors[3] else if (isNewYear) colors[4] else colors[0]

        // 1. Wide bass-reactive neon ambient bloom behind all layers
        val auraAlpha = ((0.18f + smoothBass * 0.28f + smoothKick * 0.14f) * 255).toInt().coerceIn(0, 145)
        val auraMidAlpha = ((0.08f + smoothBass * 0.14f) * 255).toInt().coerceIn(0, 90)
        auraPaint.shader = RadialGradient(
            cx,
            cy,
            maxR,
            intArrayOf(
                ColorUtils.setAlphaComponent(haloColor, auraAlpha),
                ColorUtils.setAlphaComponent(colors[2], auraMidAlpha),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.45f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxR, auraPaint)

        // 2. Bass-reactive flying radial star/ember particles behind wave crests
        val particleVisibility = (0.35f + smoothBass * 0.65f).coerceIn(0f, 1f)
        for (i in 0 until PARTICLE_COUNT) {
            val prog = pProgress[i]
            if (prog >= 1f) continue
            val r = baseR + prog * (maxR - baseR - 2f * density)
            val px = cx + cos(pAngle[i]) * r
            val py = cy + sin(pAngle[i]) * r
            val fade = (sin(prog * Math.PI.toFloat())).coerceIn(0f, 1f) * particleVisibility
            val pCol = when (pColorIdx[i]) {
                0 -> Color.WHITE
                1 -> colors[2] // Cyan
                2 -> colors[3] // Pink / Emerald
                else -> colors[4] // Gold / Mint
            }
            particleGlowPaint.color = ColorUtils.setAlphaComponent(pCol, (fade * 72f).toInt().coerceIn(0, 255))
            canvas.drawCircle(px, py, pSize[i] * 2.2f, particleGlowPaint)

            particlePaint.color = ColorUtils.setAlphaComponent(pCol, (fade * 215f).toInt().coerceIn(0, 255))
            canvas.drawCircle(px, py, pSize[i], particlePaint)
        }

        // 3. Trap Nation 6-layer stacked filled smooth waves (back-to-front)
        val kickLift = (smoothBass * 0.14f + smoothKick * 0.10f) * maxAmp
        val clampR = maxR - 2f * density
        for (l in 0 until LAYER_COUNT) {
            val bands = layerBands[l]
            val scale = layerAmpScales[l]
            for (i in 0 until bandCount) {
                val r = (baseR + 1.5f * density + bands[i] * maxAmp * scale + kickLift * scale)
                    .coerceAtMost(clampR)
                layerX[i] = cx + cosTable[i] * r
                layerY[i] = cy + sinTable[i] * r
            }
            val path = layerPaths[l]
            buildSmoothClosedWavePath(layerX, layerY, path)

            val fillAlpha = when (l) {
                0 -> 205
                1 -> 215
                2 -> 225
                3 -> 235
                4 -> 240
                else -> 252 // Crisp pure-white front wave
            }
            layerFillPaint.color = ColorUtils.setAlphaComponent(colors[l], fillAlpha)
            canvas.drawPath(path, layerFillPaint)

            if (l == 0) {
                // Soft outer neon rim around outermost violet wave
                layerRimPaint.color = ColorUtils.setAlphaComponent(colors[0], ((0.28f + smoothBass * 0.30f) * 255).toInt().coerceIn(0, 165))
                layerRimPaint.strokeWidth = 3.5f * density
                canvas.drawPath(path, layerRimPaint)
            } else if (l == LAYER_COUNT - 1) {
                // Crisp glowing edge on frontmost white wave
                layerRimPaint.color = ColorUtils.setAlphaComponent(Color.WHITE, 235)
                layerRimPaint.strokeWidth = 1.4f * density
                canvas.drawPath(path, layerRimPaint)
            }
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
        private const val LAYER_COUNT = 6
        private const val PARTICLE_COUNT = 28
        private const val POLL_INTERVAL_MS = 350L
        private const val FRAME_INTERVAL_MS = 16L
        private const val SILENCE_HOLD_MS = 450L
    }
}
