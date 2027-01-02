package com.naua_security_mirage.app.ui.view

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin

/**
 * Result of analyzing one FFT audio frame.
 */
data class FftFrameResult(
    val bands: FloatArray,
    val bass: Float,
    val kick: Float,
    val isSilent: Boolean
)

/**
 * Stateful adaptive-gain FFT analyzer with silence gate and kick transient detection.
 * Produces a mirrored Trap Nation mountain spectrum where sub-bass/bass peak cleanly
 * at 12 o'clock (index 0 / last) and taper symmetrically down both flanks to 6 o'clock.
 */
class BeatSpectrumAnalyzer(
    val bandCount: Int = MusicBeatMath.DEFAULT_BAND_COUNT
) {
    private val safeBands = bandCount.coerceAtLeast(4)
    private var rollingPeak = MIN_PEAK_FLOOR
    private var rollingBassAvg = 0f

    fun reset() {
        rollingPeak = MIN_PEAK_FLOOR
        rollingBassAvg = 0f
    }

    fun analyze(fft: ByteArray): FftFrameResult {
        val out = FloatArray(safeBands)
        val binCount = fft.size / 2
        if (binCount < 6) {
            return FftFrameResult(out, bass = 0f, kick = 0f, isSilent = true)
        }

        val mags = FloatArray(binCount)
        var maxMag = 0f
        var energySum = 0f
        val maxUsableBin = (binCount * 0.72f).toInt().coerceAtLeast(6).coerceAtMost(binCount - 1)
        for (k in 1..maxUsableBin) {
            val re = fft[2 * k].toFloat()
            val im = fft[2 * k + 1].toFloat()
            val m = hypot(re.toDouble(), im.toDouble()).toFloat()
            mags[k] = m
            if (m > maxMag) maxMag = m
            energySum += m
        }

        val avgEnergy = energySum / maxUsableBin.coerceAtLeast(1)
        if (avgEnergy < SILENCE_AVG_THRESHOLD && maxMag < SILENCE_PEAK_THRESHOLD) {
            rollingPeak = (rollingPeak * 0.96f).coerceAtLeast(MIN_PEAK_FLOOR)
            rollingBassAvg *= 0.85f
            return FftFrameResult(out, bass = 0f, kick = 0f, isSilent = true)
        }

        // Instant upward gain tracking, slow decay downward so quiet tracks stay lively.
        if (maxMag > rollingPeak) {
            rollingPeak = rollingPeak * 0.32f + maxMag * 0.68f
        } else {
            rollingPeak = (rollingPeak * PEAK_DECAY).coerceAtLeast(MIN_PEAK_FLOOR)
        }
        val gainScale = rollingPeak.coerceAtLeast(MIN_PEAK_FLOOR)

        // Sub-bass & bass energy (bins 1..8)
        val bassEnd = minOf(8, maxUsableBin)
        var bassSum = 0f
        var bassPeak = 0f
        for (k in 1..bassEnd) {
            bassSum += mags[k]
            if (mags[k] > bassPeak) bassPeak = mags[k]
        }
        val bassRaw = (bassSum / bassEnd.coerceAtLeast(1)) * 0.62f + bassPeak * 0.38f
        val bass = normalizeGain(bassRaw, gainScale * 0.84f, gamma = 0.70f)
        val kick = ((bass - rollingBassAvg) * 2.6f).coerceIn(0f, 1f)
        rollingBassAvg = rollingBassAvg * 0.80f + bass * 0.20f

        // Logarithmic half-spectrum from bass (index 0 = top / 12 o'clock) to highs (mid = 6 o'clock)
        val half = safeBands / 2
        val halfBands = FloatArray(half)
        val minLog = ln(1.0)
        val maxLog = ln(maxUsableBin.toDouble())
        for (i in 0 until half) {
            val t0 = i.toDouble() / half
            val t1 = (i + 1).toDouble() / half
            val b0 = exp(minLog + (maxLog - minLog) * t0).toInt().coerceIn(1, maxUsableBin)
            val b1 = exp(minLog + (maxLog - minLog) * t1).toInt().coerceIn(b0, maxUsableBin)
            var peak = 0f
            var sum = 0f
            var count = 0
            for (k in b0..b1) {
                val m = mags[k]
                if (m > peak) peak = m
                sum += m
                count++
            }
            val blended = if (count > 0) peak * 0.70f + (sum / count) * 0.30f else 0f
            val normPos = i.toFloat() / half.coerceAtLeast(1)
            // Classic Trap Nation mountain profile: stronger bass crest at top, gently tapering highs.
            val profile = (1.12f - normPos * 0.34f).coerceIn(0.70f, 1.15f)
            val hiLift = 1f + normPos * 0.42f
            halfBands[i] = normalizeGain(blended * hiLift, gainScale, gamma = 0.72f) * profile
        }

        // Mirror symmetrically left & right down the circle
        for (i in 0 until safeBands) {
            val dist = if (i < half) i else (safeBands - 1 - i)
            out[i] = halfBands[dist.coerceIn(0, half - 1)].coerceIn(0f, 1f)
        }

        // 3-point circular spatial smoothing for silky Trap Nation crests
        val smoothed = FloatArray(safeBands)
        for (i in 0 until safeBands) {
            val prev = out[(i - 1 + safeBands) % safeBands]
            val cur = out[i]
            val next = out[(i + 1) % safeBands]
            smoothed[i] = (prev * 0.22f + cur * 0.56f + next * 0.22f).coerceIn(0f, 1f)
        }

        return FftFrameResult(
            bands = smoothed,
            bass = bass,
            kick = kick,
            isSilent = false
        )
    }

    private fun normalizeGain(value: Float, scale: Float, gamma: Float): Float {
        if (value <= 0f || scale <= 0f) return 0f
        val norm = (value / scale).coerceIn(0f, 1.35f)
        return norm.pow(gamma).coerceIn(0f, 1f)
    }

    companion object {
        const val MIN_PEAK_FLOOR = 14f
        const val PEAK_DECAY = 0.985f
        const val SILENCE_AVG_THRESHOLD = 2.2f
        const val SILENCE_PEAK_THRESHOLD = 6.5f
    }
}

/**
 * Pure JVM math helper for converting Android Visualizer FFT byte arrays
 * into smooth normalized radial spectrum bands and bass energy.
 */
object MusicBeatMath {

    const val DEFAULT_BAND_COUNT = 48

    fun computeBandsFromFft(
        fft: ByteArray,
        bandCount: Int = DEFAULT_BAND_COUNT
    ): Pair<FloatArray, Float> {
        val safeBands = bandCount.coerceAtLeast(1)
        val bands = FloatArray(safeBands)
        val binCount = fft.size / 2
        if (binCount < 4) return bands to 0f

        val mags = FloatArray(binCount)
        for (k in 1 until binCount) {
            val re = fft[2 * k].toFloat()
            val im = fft[2 * k + 1].toFloat()
            mags[k] = hypot(re.toDouble(), im.toDouble()).toFloat()
        }

        val bassEnd = minOf(6, binCount - 1)
        var bassSum = 0f
        var bassCount = 0
        for (k in 1..bassEnd) {
            bassSum += mags[k]
            bassCount++
        }
        val bassAvg = if (bassCount > 0) bassSum / bassCount else 0f
        val bass = normalizeMagnitude(bassAvg, scale = 52f)

        val maxBin = (binCount * 0.78f).toInt().coerceAtLeast(4).coerceAtMost(binCount - 1)
        val minLog = ln(1.0)
        val maxLog = ln(maxBin.toDouble())
        for (i in 0 until safeBands) {
            val t0 = i.toDouble() / safeBands
            val t1 = (i + 1).toDouble() / safeBands
            val b0 = exp(minLog + (maxLog - minLog) * t0).toInt().coerceIn(1, maxBin)
            val b1 = exp(minLog + (maxLog - minLog) * t1).toInt().coerceIn(b0, maxBin)
            var peak = 0f
            for (k in b0..b1) {
                if (mags[k] > peak) peak = mags[k]
            }
            val tilt = 1f + (i.toFloat() / safeBands) * 0.55f
            bands[i] = normalizeMagnitude(peak * tilt, scale = 60f)
        }

        val symmetric = FloatArray(safeBands)
        val half = safeBands / 2
        for (i in 0 until safeBands) {
            val dist = if (i < half) i else (safeBands - 1 - i)
            val mappedIdx = ((dist.toFloat() / half.coerceAtLeast(1)) * (safeBands - 1)).toInt()
                .coerceIn(0, safeBands - 1)
            symmetric[i] = bands[mappedIdx]
        }

        return symmetric to bass
    }

    fun smoothToward(current: FloatArray, target: FloatArray, factor: Float = 0.24f) {
        val len = minOf(current.size, target.size)
        val safeFactor = factor.coerceIn(0.01f, 1f)
        for (i in 0 until len) {
            current[i] = current[i] + (target[i] - current[i]) * safeFactor
        }
    }

    /**
     * Snappy upward attack on beats and silky downward decay for smooth Trap Nation wave motion.
     */
    fun smoothAsymmetric(
        current: FloatArray,
        target: FloatArray,
        attack: Float = 0.58f,
        decay: Float = 0.19f
    ) {
        val len = minOf(current.size, target.size)
        val safeAttack = attack.coerceIn(0.01f, 1f)
        val safeDecay = decay.coerceIn(0.01f, 1f)
        for (i in 0 until len) {
            val cur = current[i]
            val tgt = target[i]
            val factor = if (tgt > cur) safeAttack else safeDecay
            current[i] = (cur + (tgt - cur) * factor).coerceIn(0f, 1f)
        }
    }

    fun organicFallbackBands(
        timeSec: Float,
        bandCount: Int = DEFAULT_BAND_COUNT
    ): Pair<FloatArray, Float> {
        val safeBands = bandCount.coerceAtLeast(1)
        val bands = FloatArray(safeBands)
        val beatPhase = (timeSec * 2.0f) % 1.0f // ~120 BPM gentle pulse
        val kick = exp(-beatPhase * 5.8f)
        val half = (safeBands / 2).coerceAtLeast(1)
        for (i in 0 until safeBands) {
            val dist = if (i < half) i else (safeBands - 1 - i)
            val norm = dist.toFloat() / half
            val wave = (sin(norm * Math.PI.toFloat() * 3f + timeSec * 4.4f) * 0.5f + 0.5f)
            val shimmer = (sin(norm * Math.PI.toFloat() * 6f - timeSec * 6.2f) * 0.5f + 0.5f)
            val bassWeight = (1.05f - norm * 0.45f).coerceIn(0.42f, 1.05f)
            bands[i] = (0.08f + kick * 0.62f * bassWeight * (0.45f + wave * 0.55f) + shimmer * 0.18f)
                .coerceIn(0f, 1f)
        }
        return bands to (kick * 0.80f).coerceIn(0f, 1f)
    }

    private fun normalizeMagnitude(value: Float, scale: Float): Float {
        if (value <= 0f) return 0f
        val raw = (value / scale).coerceIn(0f, 1.4f)
        return (raw.pow(0.78f)).coerceIn(0f, 1f)
    }

    fun unitCircleCos(index: Int, count: Int): Float =
        cos(index * (Math.PI * 2.0 / count) - Math.PI / 2.0).toFloat()

    fun unitCircleSin(index: Int, count: Int): Float =
        sin(index * (Math.PI * 2.0 / count) - Math.PI / 2.0).toFloat()
}
