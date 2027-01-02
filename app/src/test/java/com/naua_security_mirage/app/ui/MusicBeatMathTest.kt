package com.naua_security_mirage.app.ui

import com.naua_security_mirage.app.ui.view.MusicBeatMath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicBeatMathTest {

    @Test
    fun emptyOrShortFftReturnsZerosSafely() {
        val (emptyBands, emptyBass) = MusicBeatMath.computeBandsFromFft(ByteArray(0))
        assertEquals(MusicBeatMath.DEFAULT_BAND_COUNT, emptyBands.size)
        assertEquals(0f, emptyBass, 0.0001f)
        assertTrue(emptyBands.all { it == 0f })

        val (tinyBands, tinyBass) = MusicBeatMath.computeBandsFromFft(ByteArray(4))
        assertEquals(0f, tinyBass, 0.0001f)
        assertTrue(tinyBands.all { it == 0f })
    }

    @Test
    fun lowFrequencySpikeProducesPositiveBassAndBoundedBands() {
        val fft = ByteArray(128)
        fft[2] = 90
        fft[3] = 40
        fft[4] = 75
        fft[5] = -30
        val (bands, bass) = MusicBeatMath.computeBandsFromFft(fft)
        assertTrue("Expected noticeable bass energy, got $bass", bass > 0.35f)
        assertTrue("All bands must be in [0,1]", bands.all { it in 0f..1f })
        assertTrue("Expected at least one active band", bands.any { it > 0.3f })
    }

    @Test
    fun smoothTowardConvergesGradually() {
        val current = floatArrayOf(0f, 1f)
        val target = floatArrayOf(1f, 0f)
        MusicBeatMath.smoothToward(current, target, factor = 0.25f)
        assertEquals(0.25f, current[0], 0.0001f)
        assertEquals(0.75f, current[1], 0.0001f)
    }

    @Test
    fun organicFallbackBandsAreNormalized() {
        val (bands, bass) = MusicBeatMath.organicFallbackBands(1.25f)
        assertEquals(MusicBeatMath.DEFAULT_BAND_COUNT, bands.size)
        assertTrue(bass in 0f..1f)
        assertTrue(bands.all { it in 0f..1f })
    }
}
