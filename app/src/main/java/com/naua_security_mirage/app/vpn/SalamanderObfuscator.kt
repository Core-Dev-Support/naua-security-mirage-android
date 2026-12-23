package com.naua_security_mirage.app.vpn

import java.security.SecureRandom

/**
 * Pure Kotlin RFC 7693 BLAKE2b-256 and Hysteria 2 Salamander packet obfuscator.
 *
 * Matches Xray-core `transport/internet/finalmask/salamander/salamander.go`:
 * - Packet layout: `[8-byte random salt][payload XOR BLAKE2b-256(psk || salt)]`
 * - Minimum PSK length: 4 bytes
 *
 * Zero external dependencies so it runs on Android API 23+ and JVM unit tests.
 */
object SalamanderObfuscator {

    const val MIN_PSK_LENGTH = 4
    const val SALT_LENGTH = 8
    private const val KEY_LENGTH = 32
    private const val QUIC_PROBE_SIZE = 1200

    private val random = SecureRandom()

    private val IV = longArrayOf(
        0x6a09e667f3bcc908L,
        -0x4498517a7b3558c5L, // 0xbb67ae8584caa73b
        0x3c6ef372fe94f82bL,
        -0x5ab00ac5a0e2c90fL, // 0xa54ff53a5f1d36f1
        0x510e527fade682d1L,
        -0x64fa9773d4c193e1L, // 0x9b05688c2b3e6c1f
        0x1f83d9abfb41bd6bL,
        0x5be0cd19137e2179L
    )

    private val SIGMA = arrayOf(
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3),
        intArrayOf(11, 8, 12, 0, 5, 2, 15, 13, 10, 14, 3, 6, 7, 1, 9, 4),
        intArrayOf(7, 9, 3, 1, 13, 12, 11, 14, 2, 6, 5, 10, 4, 0, 15, 8),
        intArrayOf(9, 0, 5, 7, 2, 4, 10, 15, 14, 1, 11, 12, 6, 8, 3, 13),
        intArrayOf(2, 12, 6, 10, 0, 11, 8, 3, 4, 13, 7, 5, 15, 14, 1, 9),
        intArrayOf(12, 5, 1, 15, 14, 13, 4, 10, 0, 7, 6, 3, 9, 2, 8, 11),
        intArrayOf(13, 11, 7, 14, 12, 1, 3, 9, 5, 0, 15, 4, 8, 6, 2, 10),
        intArrayOf(6, 15, 14, 9, 11, 3, 0, 8, 12, 2, 13, 7, 1, 4, 10, 5),
        intArrayOf(10, 2, 8, 4, 7, 6, 1, 5, 15, 11, 9, 14, 3, 12, 13, 0),
        intArrayOf(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15),
        intArrayOf(14, 10, 4, 8, 9, 15, 13, 6, 1, 12, 0, 2, 11, 7, 5, 3)
    )

    fun obfuscate(payload: ByteArray, psk: String): ByteArray {
        val salt = ByteArray(SALT_LENGTH)
        random.nextBytes(salt)
        return obfuscate(payload, psk.toByteArray(Charsets.UTF_8), salt)
    }

    fun obfuscate(payload: ByteArray, psk: ByteArray, salt: ByteArray): ByteArray {
        require(psk.size >= MIN_PSK_LENGTH) { "Salamander PSK must be at least $MIN_PSK_LENGTH bytes" }
        require(salt.size == SALT_LENGTH) { "Salamander salt must be $SALT_LENGTH bytes" }

        val keyInput = ByteArray(psk.size + SALT_LENGTH)
        psk.copyInto(keyInput, 0)
        salt.copyInto(keyInput, psk.size)
        val key = blake2b256(keyInput)

        val out = ByteArray(SALT_LENGTH + payload.size)
        salt.copyInto(out, 0)
        for (i in payload.indices) {
            out[i + SALT_LENGTH] = (payload[i].toInt() xor key[i % KEY_LENGTH].toInt()).toByte()
        }
        return out
    }

    fun deobfuscate(packet: ByteArray, psk: ByteArray): ByteArray? {
        if (psk.size < MIN_PSK_LENGTH || packet.size <= SALT_LENGTH) return null
        val keyInput = ByteArray(psk.size + SALT_LENGTH)
        psk.copyInto(keyInput, 0)
        packet.copyInto(keyInput, psk.size, 0, SALT_LENGTH)
        val key = blake2b256(keyInput)

        val outLen = packet.size - SALT_LENGTH
        val out = ByteArray(outLen)
        for (i in 0 until outLen) {
            out[i] = (packet[i + SALT_LENGTH].toInt() xor key[i % KEY_LENGTH].toInt()).toByte()
        }
        return out
    }

    /**
     * Builds a 1200-byte RFC 9000 Long Header packet with a reserved unknown version
     * (`0x1a2a3a4a`) so compliant QUIC / Hysteria 2 servers answer with a UDP Version
     * Negotiation packet.
     */
    fun buildQuicVersionProbe(connIds: ByteArray? = null): ByteArray {
        val ids = connIds ?: ByteArray(16).also { random.nextBytes(it) }
        val probe = ByteArray(QUIC_PROBE_SIZE)
        probe[0] = 0xc0.toByte()
        probe[1] = 0x1a
        probe[2] = 0x2a
        probe[3] = 0x3a
        probe[4] = 0x4a
        probe[5] = 0x08 // DCID length
        for (i in 0 until 8) {
            probe[6 + i] = ids.getOrElse(i) { (i + 1).toByte() }
        }
        probe[14] = 0x08 // SCID length
        for (i in 0 until 8) {
            probe[15 + i] = ids.getOrElse(8 + i) { (i + 9).toByte() }
        }
        return probe
    }

    internal fun blake2b256(input: ByteArray): ByteArray {
        val h = IV.copyOf()
        h[0] = h[0] xor 0x01010020L // digest length = 32, fanout = 1, depth = 1

        val totalLen = input.size
        val numBlocks = if (totalLen == 0) 1 else (totalLen + 127) / 128
        val block = ByteArray(128)
        val m = LongArray(16)
        val v = LongArray(16)

        for (b in 0 until numBlocks) {
            val start = b * 128
            val end = minOf(start + 128, totalLen)
            block.fill(0)
            if (end > start) {
                input.copyInto(block, 0, start, end)
            }
            for (i in 0 until 16) {
                m[i] = readLongLE(block, i * 8)
            }

            h.copyInto(v, 0)
            IV.copyInto(v, 8)
            v[12] = v[12] xor end.toLong()
            if (b == numBlocks - 1) {
                v[14] = v[14] xor -1L
            }

            for (r in 0 until 12) {
                val s = SIGMA[r]
                g(v, 0, 4, 8, 12, m[s[0]], m[s[1]])
                g(v, 1, 5, 9, 13, m[s[2]], m[s[3]])
                g(v, 2, 6, 10, 14, m[s[4]], m[s[5]])
                g(v, 3, 7, 11, 15, m[s[6]], m[s[7]])
                g(v, 0, 5, 10, 15, m[s[8]], m[s[9]])
                g(v, 1, 6, 11, 12, m[s[10]], m[s[11]])
                g(v, 2, 7, 8, 13, m[s[12]], m[s[13]])
                g(v, 3, 4, 9, 14, m[s[14]], m[s[15]])
            }

            for (i in 0 until 8) {
                h[i] = h[i] xor v[i] xor v[i + 8]
            }
        }

        val out = ByteArray(KEY_LENGTH)
        for (i in 0 until 4) {
            writeLongLE(out, i * 8, h[i])
        }
        return out
    }

    private fun g(v: LongArray, a: Int, b: Int, c: Int, d: Int, x: Long, y: Long) {
        v[a] = v[a] + v[b] + x
        v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 32)
        v[c] = v[c] + v[d]
        v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 24)
        v[a] = v[a] + v[b] + y
        v[d] = java.lang.Long.rotateRight(v[d] xor v[a], 16)
        v[c] = v[c] + v[d]
        v[b] = java.lang.Long.rotateRight(v[b] xor v[c], 63)
    }

    private fun readLongLE(buf: ByteArray, off: Int): Long =
        (buf[off].toLong() and 0xffL) or
            ((buf[off + 1].toLong() and 0xffL) shl 8) or
            ((buf[off + 2].toLong() and 0xffL) shl 16) or
            ((buf[off + 3].toLong() and 0xffL) shl 24) or
            ((buf[off + 4].toLong() and 0xffL) shl 32) or
            ((buf[off + 5].toLong() and 0xffL) shl 40) or
            ((buf[off + 6].toLong() and 0xffL) shl 48) or
            ((buf[off + 7].toLong() and 0xffL) shl 56)

    private fun writeLongLE(buf: ByteArray, off: Int, value: Long) {
        for (i in 0 until 8) {
            buf[off + i] = ((value ushr (i * 8)) and 0xffL).toByte()
        }
    }
}
