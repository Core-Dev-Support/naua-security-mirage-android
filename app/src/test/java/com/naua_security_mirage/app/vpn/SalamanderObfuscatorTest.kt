package com.naua_security_mirage.app.vpn

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SalamanderObfuscatorTest {

    @Test
    fun blake2b256MatchesRfc7693Vectors() {
        // RFC 7693 / standard BLAKE2b-256 test vectors
        val emptyHex = "0e5751c026e543b2e8ab2eb06099daa1d1e5df47778f7787faab45cdf12fe3a8"
        val abcHex = "bddd813c634239723171ef3fee98579b94964e3bb1cb3e427262c8c068d52319"

        assertEquals(emptyHex, SalamanderObfuscator.blake2b256(ByteArray(0)).toHex())
        assertEquals(abcHex, SalamanderObfuscator.blake2b256("abc".toByteArray(Charsets.UTF_8)).toHex())
    }

    @Test
    fun obfuscateAndDeobfuscateRoundTrip() {
        val psk = "test-salamander-key1".toByteArray(Charsets.UTF_8)
        val salt = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val payload = SalamanderObfuscator.buildQuicVersionProbe(ByteArray(16) { it.toByte() })

        assertEquals(1200, payload.size)
        assertEquals(0xc0.toByte(), payload[0])

        val wrapped = SalamanderObfuscator.obfuscate(payload, psk, salt)
        assertEquals(1208, wrapped.size)
        assertArrayEquals(salt, wrapped.copyOfRange(0, 8))

        val unwrapped = SalamanderObfuscator.deobfuscate(wrapped, psk)
        assertNotNull(unwrapped)
        assertArrayEquals(payload, unwrapped)

        val wrongKey = SalamanderObfuscator.deobfuscate(wrapped, "wrong-salamander-key".toByteArray(Charsets.UTF_8))
        assertNotNull(wrongKey)
        assertTrue(!payload.contentEquals(wrongKey))
    }

    @Test
    fun rejectsShortPskAndTruncatedPacket() {
        assertNull(SalamanderObfuscator.deobfuscate(ByteArray(20), "abc".toByteArray(Charsets.UTF_8)))
        assertNull(SalamanderObfuscator.deobfuscate(ByteArray(8), "abcd".toByteArray(Charsets.UTF_8)))
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
}
