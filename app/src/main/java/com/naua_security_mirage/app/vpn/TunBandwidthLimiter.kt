package com.naua_security_mirage.app.vpn

import android.os.ParcelFileDescriptor
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import android.util.Log
import java.io.FileDescriptor
import java.io.InterruptedIOException

/**
 * Throttles bidirectional TUN packet traffic (download and upload) using independent
 * token buckets when running on the free plan. Paid plans bypass this limiter completely.
 */
class TunBandwidthLimiter(
    private val realTunFd: FileDescriptor,
    private val maxBytesPerSec: Long
) {

    @Volatile
    private var running = false

    private var appEnd: FileDescriptor? = null
    private var xrayEnd: ParcelFileDescriptor? = null
    private var upThread: Thread? = null
    private var downThread: Thread? = null

    fun start(): Int? {
        if (running) return xrayEnd?.fd
        return try {
            val appFd = FileDescriptor()
            val xrayRawFd = FileDescriptor()
            Os.socketpair(OsConstants.AF_UNIX, OsConstants.SOCK_DGRAM, 0, appFd, xrayRawFd)
            configureSocketBuffers(appFd)
            configureSocketBuffers(xrayRawFd)

            appEnd = appFd
            val adopted = ParcelFileDescriptor.adoptFd(fdInt(xrayRawFd))
            xrayEnd = adopted
            running = true

            upThread = Thread({ pump(realTunFd, appFd, TokenBucket(maxBytesPerSec)) }, "mirage-tun-up").apply {
                isDaemon = true
                start()
            }
            downThread = Thread({ pump(appFd, realTunFd, TokenBucket(maxBytesPerSec)) }, "mirage-tun-down").apply {
                isDaemon = true
                start()
            }
            adopted.fd
        } catch (t: Throwable) {
            Log.w(TAG, "Failed to start TUN bandwidth limiter, using direct fd: ${t.message}")
            stop()
            null
        }
    }

    fun stop() {
        running = false
        upThread?.interrupt()
        downThread?.interrupt()
        appEnd?.let { fd -> runCatching { Os.close(fd) } }
        appEnd = null
        xrayEnd?.let { pfd -> runCatching { pfd.close() } }
        xrayEnd = null
        upThread = null
        downThread = null
    }

    private fun pump(src: FileDescriptor, dst: FileDescriptor, bucket: TokenBucket) {
        val buffer = ByteArray(MAX_PACKET_BYTES)
        while (running && !Thread.currentThread().isInterrupted) {
            try {
                val read = Os.read(src, buffer, 0, buffer.size)
                if (read <= 0) break
                bucket.consume(read)
                if (!running) break
                var offset = 0
                while (offset < read && running) {
                    val written = Os.write(dst, buffer, offset, read - offset)
                    if (written <= 0) break
                    offset += written
                }
            } catch (e: ErrnoException) {
                if (!running || e.errno == OsConstants.EBADF || e.errno == OsConstants.EPIPE || e.errno == OsConstants.ENOTCONN) {
                    break
                }
                if (e.errno == OsConstants.EINTR || e.errno == OsConstants.EAGAIN) continue
                break
            } catch (_: InterruptedIOException) {
                break
            } catch (_: InterruptedException) {
                break
            } catch (_: Throwable) {
                break
            }
        }
    }

    private fun configureSocketBuffers(fd: FileDescriptor) {
        runCatching { Os.setsockoptInt(fd, OsConstants.SOL_SOCKET, OsConstants.SO_RCVBUF, SOCKET_BUF_BYTES) }
        runCatching { Os.setsockoptInt(fd, OsConstants.SOL_SOCKET, OsConstants.SO_SNDBUF, SOCKET_BUF_BYTES) }
    }

    private fun fdInt(fd: FileDescriptor): Int {
        val field = FileDescriptor::class.java.getDeclaredField("descriptor")
        field.isAccessible = true
        return field.getInt(fd)
    }

    private class TokenBucket(private val bytesPerSec: Long) {
        private val burstBytes = (bytesPerSec / 4L).coerceIn(128L * 1024L, 512L * 1024L).toDouble()
        private var tokens = burstBytes
        private var lastNs = System.nanoTime()

        fun consume(bytes: Int) {
            val now = System.nanoTime()
            val elapsedNs = (now - lastNs).coerceAtLeast(0L)
            lastNs = now
            tokens = (tokens + elapsedNs * (bytesPerSec / 1_000_000_000.0)).coerceAtMost(burstBytes)
            tokens -= bytes
            if (tokens < 0.0) {
                val waitMs = ((-tokens) * 1000.0 / bytesPerSec).toLong().coerceAtLeast(1L)
                Thread.sleep(waitMs)
                val after = System.nanoTime()
                val sleptNs = (after - lastNs).coerceAtLeast(0L)
                lastNs = after
                tokens = (tokens + sleptNs * (bytesPerSec / 1_000_000_000.0)).coerceAtMost(burstBytes)
            }
        }
    }

    companion object {
        private const val TAG = "TunBandwidthLimiter"
        private const val MAX_PACKET_BYTES = 32 * 1024
        private const val SOCKET_BUF_BYTES = 2 * 1024 * 1024
        const val FREE_PLAN_75_MBPS_BYTES_PER_SEC = 75L * 125_000L
    }
}
