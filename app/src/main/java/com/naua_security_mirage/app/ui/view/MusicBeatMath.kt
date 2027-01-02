package com.naua_security_mirage.app.ui.view

import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow

/**
 * Pure JVM math helper for converting Android Visualizer FFT byte arrays
 * into smooth normalized radial spectrum bands and bass energy.
 */
object MusicBeatMath {

    const val DEFAULT_BAND_COUNT = 40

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

        // Bass energy (low frequency bins 1..6)
        val bassEnd = minOf(6, binCount - 1)
        var bassSum = 0f
        var bassCount = 0
        for (k in 1..bassEnd) {
            bassSum += mags[k]
            bassCount++
        }
        val bassAvg = if (bassCount > 0) bassSum / bassCount else 0f
        val bass = normalizeMagnitude(bassAvg, scale = 52f)

        // Logarithmic mapping across usable spectrum (skip DC and highest noise bins)
        val maxBin = (binCount * 0.78f).toInt().coerceAtLeast(4).coerceAtMost(binCount - 1)
        val minLog = ln(1.0)
        val maxLog = ln(maxBin.toDouble())
        for (i in 0 until safeBands) {
            val t0 = i.toDouble() / safeBands
            val t1 = (i + 1).toDouble() / safeBands
            val b0 = kotlin.math.exp(minLog + (maxLog - minLog) * t0).toInt().coerceIn(1, maxBin)
            val b1 = kotlin.math.exp(minLog + (maxLog - minLog) * t1).toInt().coerceIn(b0, maxBin)
            var peak = 0f
            for (k in b0..b1) {
                if (mags[k] > peak) peak = mags[k]
            }
            // Slight high-end boost so upper bars visibly dance too
            val tilt = 1f + (i.toFloat() / safeBands) * 0.55f
            bands[i] = normalizeMagnitude(peak * tilt, scale = 60f)
        }

        // Mirror softly for balanced circular symmetry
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

    fun organicFallbackBands(
        timeSec: Float,
        bandCount: Int = DEFAULT_BAND_COUNT
    ): Pair<FloatArray, Float> {
        val safeBands = bandCount.coerceAtLeast(1)
        val bands = FloatArray(safeBands)
        val beatPhase = (timeSec * 2.0f) % 1.0f // ~120 BPM gentle pulse
        val kick = kotlin.math.exp(-beatPhase * 5.8f)
        for (i in 0 until safeBands) {
            val norm = i.toFloat() / safeBands
            val wave = (kotlin.math.sin(norm * Math.PI.toFloat() * 4f + timeSec * 4.2f) * 0.5f + 0.5f)
            val shimmer = (kotlin.math.sin(i * 1.7f + timeSec * 6.5f) * 0.5f + 0.5f)
            bands[i] = (0.08f + kick * 0.55f * (0.4f + wave * 0.6f) + shimmer * 0.18f).coerceIn(0f, 1f)
        }
        return bands to (kick * 0.75f).coerceIn(0f, 1f)
    }

    private fun normalizeMagnitude(value: Float, scale: Float): Float {
        if (value <= 0f) return 0f
        val raw = (value / scale).coerceIn(0f, 1.4f)
        return (raw.pow(0.78f)).coerceIn(0f, 1f)
    }
}
