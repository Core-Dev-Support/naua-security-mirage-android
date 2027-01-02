package com.naua_security_mirage.app.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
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

/**
 * YouTube-style fluid circular audio wave visualizer hugging the Connect button.
 *
 * - Reads ONLY FFT frequency bins from Android's `Visualizer(0)` with normalized
 *   scaling so quiet and loud playback both react dynamically. Never records audio.
 * - Uses `AudioManager.AudioPlaybackCallback` (API 26+) plus a lightweight poll
 *   for instant automatic activation/deactivation when media starts or pauses.
 * - Sleeps completely (`visibility = GONE`, zero frame callbacks) when silent or disabled.
 */
class MusicBeatVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val bandCount = MusicBeatMath.DEFAULT_BAND_COUNT
    private val analyzer = BeatSpectrumAnalyzer(bandCount)
    private val smoothBands = FloatArray(bandCount)
    private val targetBands = FloatArray(bandCount)
    private val echoBands = FloatArray(bandCount)
    private var smoothBass = 0f
    private var targetBass = 0f
    private var smoothKick = 0f
    private var targetKick = 0f

    // Pre-allocated drawing geometry (zero allocations per frame)
    private val primaryWavePath = Path()
    private val echoWavePath = Path()
    private val primaryX = FloatArray(bandCount)
    private val primaryY = FloatArray(bandCount)
    private val echoX = FloatArray(bandCount)
    private val echoY = FloatArray(bandCount)
    private val shaderMatrix = Matrix()

    private var cachedSweepShader: SweepGradient? = null
    private var cachedShaderPaletteKey = 0
    private var cachedCenterX = -1f
    private var cachedCenterY = -1f

    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val echoFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val echoStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val waveFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val waveHaloPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val waveCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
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

    private val density = resources.displayMetrics.density
    private var innerRadiusOffsetPx = 94f * density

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
                return
            }

            val nowMs = SystemClock.uptimeMillis()
            if (musicActive && usingFallbackBeat) {
                val t = (nowMs - startTimeMs) / 1000f
                val (fbBands, fbBass) = MusicBeatMath.organicFallbackBands(t, bandCount)
                System.arraycopy(fbBands, 0, targetBands, 0, bandCount)
                targetBass = fbBass
                targetKick = (fbBass - smoothBass).coerceAtLeast(0f) * 1.6f
                lastAudioEnergyMs = nowMs
            } else if (!usingFallbackBeat && visualizer != null) {
                val silentForMs = nowMs - lastAudioEnergyMs
                if (silentForMs > SILENCE_HOLD_MS) {
                    targetBands.fill(0f)
                    targetBass = 0f
                    targetKick = 0f
                }
            }

            // Snappy beat attack, silky decay
            MusicBeatMath.smoothAsymmetric(smoothBands, targetBands, attack = 0.58f, decay = 0.19f)
            MusicBeatMath.smoothAsymmetric(echoBands, smoothBands, attack = 0.30f, decay = 0.11f)
            smoothBass += (targetBass - smoothBass) * if (targetBass > smoothBass) 0.55f else 0.16f
            smoothKick += (targetKick - smoothKick) * if (targetKick > smoothKick) 0.65f else 0.15f

            val hasEnergy = (musicActive && (usingFallbackBeat || (nowMs - lastAudioEnergyMs) <= SILENCE_HOLD_MS)) ||
                smoothBass > 0.008f ||
                smoothKick > 0.008f ||
                anyAbove(smoothBands, 0.008f) ||
                anyAbove(echoBands, 0.008f)

            if (hasEnergy) {
                if (visibility != VISIBLE) visibility = VISIBLE
                invalidate()
                handler.postDelayed(this, FRAME_INTERVAL_MS)
            } else {
                smoothBands.fill(0f)
                echoBands.fill(0f)
                smoothBass = 0f
                smoothKick = 0f
                animRunning = false
                visibility = GONE
            }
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
            innerRadiusOffsetPx = diameterPx * 0.5f + 5f * density
            invalidate()
        }
    }

    fun configure(enabled: Boolean, isNewYear: Boolean, isConnected: Boolean) {
        val paletteChanged = this.isNewYear != isNewYear || this.isConnected != isConnected
        this.isNewYear = isNewYear
        this.isConnected = isConnected
        if (paletteChanged) {
            cachedShaderPaletteKey = 0
        }
        if (this.featureEnabled != enabled) {
            this.featureEnabled = enabled
            syncEngine()
        } else if (enabled) {
            // Re-evaluate playback immediately when returning or switching state.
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
            smoothBands.fill(0f)
            echoBands.fill(0f)
            smoothBass = 0f
            smoothKick = 0f
            handler.removeCallbacks(frameRunnable)
            animRunning = false
            visibility = GONE
            return
        }
        startTimeMs = SystemClock.uptimeMillis()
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
                            // Unused: fluid wave uses normalized FFT bins only.
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft == null || !featureEnabled || !foregroundActive) return
                            val result = analyzer.analyze(fft)
                            if (result.isSilent) {
                                return
                            }
                            lastAudioEnergyMs = SystemClock.uptimeMillis()
                            System.arraycopy(result.bands, 0, targetBands, 0, minOf(result.bands.size, targetBands.size))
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
            // Some OEM ROMs deny global audio session 0 even with RECORD_AUDIO;
            // fall back to a soft rhythmic wave while AudioManager reports active music.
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

    private fun paletteColors(): IntArray = when {
        isConnected -> intArrayOf(
            0xFF34D399.toInt(),
            0xFF06B6D4.toInt(),
            0xFF2DD4BF.toInt(),
            0xFF34D399.toInt()
        )
        isNewYear -> intArrayOf(
            0xFFF2CA6B.toInt(),
            0xFF38BDF8.toInt(),
            0xFFF59E0B.toInt(),
            0xFFF2CA6B.toInt()
        )
        else -> intArrayOf(
            0xFF38BDF8.toInt(),
            0xFF8B5CF6.toInt(),
            0xFF22D3EE.toInt(),
            0xFF38BDF8.toInt()
        )
    }

    private fun ensureSweepShader(cx: Float, cy: Float): SweepGradient {
        val key = (if (isConnected) 4 else if (isNewYear) 2 else 1)
        val existing = cachedSweepShader
        if (existing != null && cachedShaderPaletteKey == key && cachedCenterX == cx && cachedCenterY == cy) {
            return existing
        }
        val grad = SweepGradient(cx, cy, paletteColors(), null)
        cachedSweepShader = grad
        cachedShaderPaletteKey = key
        cachedCenterX = cx
        cachedCenterY = cy
        return grad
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
        val baseR = innerRadiusOffsetPx.coerceIn(maxR * 0.56f, maxR * 0.78f)
        val maxAmp = (maxR - baseR - 4f * density).coerceAtLeast(8f * density)

        val colors = paletteColors()
        val colorA = colors[0]
        val colorB = colors[1]

        val nowSec = (SystemClock.uptimeMillis() - startTimeMs) * 0.001f
        val rotDeg = (nowSec * 22f) % 360f
        val echoPhaseRad = (nowSec * 0.45f).toDouble()

        // 1. Bass-driven radial ambient aura behind the orb
        val auraAlpha = ((0.11f + smoothBass * 0.24f + smoothKick * 0.12f) * 255).toInt().coerceIn(0, 130)
        val auraMidAlpha = ((0.04f + smoothBass * 0.12f) * 255).toInt().coerceIn(0, 80)
        auraPaint.shader = RadialGradient(
            cx,
            cy,
            maxR,
            intArrayOf(
                ColorUtils.setAlphaComponent(colorA, auraAlpha),
                ColorUtils.setAlphaComponent(colorB, auraMidAlpha),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.42f, 0.76f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxR, auraPaint)

        // Compute primary & outer echo wave points strictly clamped inside view bounds
        val step = Math.PI * 2.0 / bandCount
        val kickLift = (smoothBass * 0.18f + smoothKick * 0.14f) * maxAmp
        for (i in 0 until bandCount) {
            val baseAngle = i * step - Math.PI / 2.0
            val cosA = cos(baseAngle).toFloat()
            val sinA = sin(baseAngle).toFloat()

            val primaryR = (baseR + 2f * density + smoothBands[i] * maxAmp * 0.78f + kickLift)
                .coerceAtMost(maxR - 2.5f * density)
            primaryX[i] = cx + cosA * primaryR
            primaryY[i] = cy + sinA * primaryR

            val echoAngle = baseAngle + echoPhaseRad
            val echoR = (baseR + 4f * density + echoBands[i] * maxAmp * 0.90f + kickLift * 0.85f)
                .coerceAtMost(maxR - 1.5f * density)
            echoX[i] = cx + cos(echoAngle).toFloat() * echoR
            echoY[i] = cy + sin(echoAngle).toFloat() * echoR
        }

        buildSmoothClosedWavePath(echoX, echoY, echoWavePath)
        buildSmoothClosedWavePath(primaryX, primaryY, primaryWavePath)

        val sweep = ensureSweepShader(cx, cy)
        shaderMatrix.setRotate(rotDeg, cx, cy)
        sweep.setLocalMatrix(shaderMatrix)

        // 2. Outer translucent echo wave (soft depth trail)
        echoFillPaint.color = ColorUtils.setAlphaComponent(
            colorB,
            ((0.06f + smoothBass * 0.11f) * 255).toInt().coerceIn(0, 60)
        )
        canvas.drawPath(echoWavePath, echoFillPaint)

        echoStrokePaint.shader = sweep
        echoStrokePaint.strokeWidth = 2.0f * density
        echoStrokePaint.alpha = ((0.26f + smoothBass * 0.25f) * 255).toInt().coerceIn(0, 140)
        canvas.drawPath(echoWavePath, echoStrokePaint)

        // 3. Primary luminous YouTube-style fluid wave (fill + outer halo + crisp core stroke)
        waveFillPaint.color = ColorUtils.setAlphaComponent(
            colorA,
            ((0.10f + smoothBass * 0.16f) * 255).toInt().coerceIn(0, 82)
        )
        canvas.drawPath(primaryWavePath, waveFillPaint)

        waveHaloPaint.shader = sweep
        waveHaloPaint.strokeWidth = 6.5f * density
        waveHaloPaint.alpha = ((0.22f + smoothBass * 0.24f + smoothKick * 0.14f) * 255).toInt().coerceIn(0, 145)
        canvas.drawPath(primaryWavePath, waveHaloPaint)

        waveCorePaint.shader = sweep
        waveCorePaint.strokeWidth = 2.4f * density
        waveCorePaint.alpha = ((0.72f + smoothBass * 0.28f) * 255).toInt().coerceIn(0, 255)
        canvas.drawPath(primaryWavePath, waveCorePaint)

        // 4. Crisp inner kick-reactive rim ring hugging the button
        innerRimPaint.shader = sweep
        innerRimPaint.strokeWidth = (1.2f + smoothKick * 1.4f) * density
        innerRimPaint.alpha = ((0.30f + smoothBass * 0.45f) * 255).toInt().coerceIn(0, 210)
        canvas.drawCircle(cx, cy, baseR, innerRimPaint)
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(pollRunnable)
        handler.removeCallbacks(frameRunnable)
        unregisterPlaybackCallback()
        releaseVisualizer()
        animRunning = false
        super.onDetachedFromWindow()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 350L
        private const val FRAME_INTERVAL_MS = 16L
        private const val SILENCE_HOLD_MS = 450L
    }
}
