package com.naua_security_mirage.app.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.AudioManager
import android.media.audiofx.Visualizer
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import androidx.core.graphics.ColorUtils
import kotlin.math.cos
import kotlin.math.sin

/**
 * Pure-Canvas radial beat visualizer hugging the circular Connect button.
 *
 * Reads ONLY FFT energy bins from Android's `Visualizer(0)` while music is
 * actively playing (`AudioManager.isMusicActive`), never recording or storing
 * audio. Sleeps with zero frame callbacks whenever disabled, paused, or silent.
 */
class MusicBeatVisualizerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val bandCount = MusicBeatMath.DEFAULT_BAND_COUNT
    private val smoothBands = FloatArray(bandCount)
    private val targetBands = FloatArray(bandCount)
    private var smoothBass = 0f
    private var targetBass = 0f

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val auraPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private var visualizer: Visualizer? = null
    private var usingFallbackBeat = false
    private var musicActive = false
    private var featureEnabled = false
    private var foregroundActive = false
    private var isNewYear = false
    private var isConnected = false
    private var animRunning = false
    private var startTimeMs = SystemClock.uptimeMillis()

    private val density = resources.displayMetrics.density
    private var innerRadiusOffsetPx = 94f * density

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!featureEnabled || !foregroundActive) return
            val nowMusic = try {
                audioManager?.isMusicActive == true
            } catch (_: Throwable) {
                false
            }
            if (nowMusic != musicActive) {
                musicActive = nowMusic
                if (musicActive) {
                    attachVisualizer()
                    startAnimLoop()
                } else {
                    releaseVisualizer()
                    targetBands.fill(0f)
                    targetBass = 0f
                }
            }
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    private val frameRunnable = object : Runnable {
        override fun run() {
            if (!featureEnabled || !foregroundActive) {
                animRunning = false
                return
            }
            if (musicActive && usingFallbackBeat) {
                val t = (SystemClock.uptimeMillis() - startTimeMs) / 1000f
                val (fbBands, fbBass) = MusicBeatMath.organicFallbackBands(t, bandCount)
                System.arraycopy(fbBands, 0, targetBands, 0, bandCount)
                targetBass = fbBass
            }

            MusicBeatMath.smoothToward(smoothBands, targetBands, factor = 0.26f)
            smoothBass += (targetBass - smoothBass) * 0.24f

            invalidate()

            val hasEnergy = musicActive || smoothBass > 0.01f || smoothBands.any { it > 0.01f }
            if (hasEnergy) {
                handler.postDelayed(this, FRAME_INTERVAL_MS)
            } else {
                animRunning = false
                visibility = GONE
            }
        }
    }

    fun setInnerButtonDiameterPx(diameterPx: Float) {
        if (diameterPx > 0f) {
            innerRadiusOffsetPx = diameterPx * 0.5f + 8f * density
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
            invalidate()
        }
    }

    fun setForegroundActive(active: Boolean) {
        if (this.foregroundActive != active) {
            this.foregroundActive = active
            syncEngine()
        }
    }

    private fun syncEngine() {
        handler.removeCallbacks(pollRunnable)
        if (!featureEnabled || !foregroundActive) {
            musicActive = false
            releaseVisualizer()
            targetBands.fill(0f)
            targetBass = 0f
            smoothBands.fill(0f)
            smoothBass = 0f
            handler.removeCallbacks(frameRunnable)
            animRunning = false
            visibility = GONE
            return
        }
        startTimeMs = SystemClock.uptimeMillis()
        pollRunnable.run()
    }

    private fun startAnimLoop() {
        visibility = VISIBLE
        if (!animRunning) {
            animRunning = true
            handler.removeCallbacks(frameRunnable)
            handler.post(frameRunnable)
        }
    }

    private fun attachVisualizer() {
        releaseVisualizer()
        usingFallbackBeat = false
        try {
            val range = Visualizer.getCaptureSizeRange()
            val captureSize = range.firstOrNull()?.coerceAtLeast(128) ?: 128
            val vis = Visualizer(0).apply {
                this.captureSize = captureSize
                setDataCaptureListener(
                    object : Visualizer.OnDataCaptureListener {
                        override fun onWaveFormDataCapture(
                            visualizer: Visualizer?,
                            waveform: ByteArray?,
                            samplingRate: Int
                        ) {
                            // Unused: beat detection uses FFT bins only.
                        }

                        override fun onFftDataCapture(
                            visualizer: Visualizer?,
                            fft: ByteArray?,
                            samplingRate: Int
                        ) {
                            if (fft == null || !musicActive) return
                            val (bands, bass) = MusicBeatMath.computeBandsFromFft(fft, bandCount)
                            System.arraycopy(bands, 0, targetBands, 0, minOf(bands.size, targetBands.size))
                            targetBass = bass
                        }
                    },
                    Visualizer.getMaxCaptureRate() / 2,
                    false,
                    true
                )
                enabled = true
            }
            visualizer = vis
        } catch (_: Throwable) {
            // Some OEM ROMs deny global audio session 0 even with RECORD_AUDIO;
            // fall back to a soft rhythmic pulse while AudioManager reports active music.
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        val cx = w * 0.5f
        val cy = h * 0.5f
        val maxR = minOf(w, h) * 0.5f
        val baseR = innerRadiusOffsetPx.coerceIn(maxR * 0.45f, maxR * 0.72f)
        val maxBarLen = (maxR - baseR - 6f * density).coerceAtLeast(8f * density)

        val colorA = when {
            isConnected -> 0xFF34D399.toInt()
            isNewYear -> 0xFFF2CA6B.toInt()
            else -> 0xFF38BDF8.toInt()
        }
        val colorB = when {
            isConnected -> 0xFF06B6D4.toInt()
            isNewYear -> 0xFF38BDF8.toInt()
            else -> 0xFF8B5CF6.toInt()
        }

        // Bass-driven ambient aura behind button
        val auraAlpha = ((0.14f + smoothBass * 0.28f) * 255).toInt().coerceIn(0, 140)
        val auraMidAlpha = ((0.06f + smoothBass * 0.14f) * 255).toInt().coerceIn(0, 90)
        auraPaint.shader = RadialGradient(
            cx,
            cy,
            maxR,
            intArrayOf(
                ColorUtils.setAlphaComponent(colorA, auraAlpha),
                ColorUtils.setAlphaComponent(colorB, auraMidAlpha),
                Color.TRANSPARENT
            ),
            floatArrayOf(0.45f, 0.78f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, maxR, auraPaint)

        // Radial spectrum bars
        val step = (Math.PI * 2.0 / bandCount)
        barPaint.strokeWidth = 3.2f * density
        val tPhase = (SystemClock.uptimeMillis() - startTimeMs) * 0.002f
        for (i in 0 until bandCount) {
            val angle = i * step - Math.PI / 2.0
            val amp = smoothBands[i]
            val len = 3f * density + amp * maxBarLen * 0.85f + smoothBass * 5f * density
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            val x1 = cx + cosA * baseR
            val y1 = cy + sinA * baseR
            val x2 = cx + cosA * (baseR + len)
            val y2 = cy + sinA * (baseR + len)

            val blend = (sin(i * 0.3 + tPhase) + 1.0).toFloat() * 0.5f
            val baseCol = ColorUtils.blendARGB(colorA, colorB, blend)
            val barAlpha = ((0.30f + amp * 0.65f) * 255).toInt().coerceIn(0, 255)
            barPaint.color = ColorUtils.setAlphaComponent(baseCol, barAlpha)
            canvas.drawLine(x1, y1, x2, y2, barPaint)
        }
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(pollRunnable)
        handler.removeCallbacks(frameRunnable)
        releaseVisualizer()
        animRunning = false
        super.onDetachedFromWindow()
    }

    companion object {
        private const val POLL_INTERVAL_MS = 450L
        private const val FRAME_INTERVAL_MS = 28L
    }
}
