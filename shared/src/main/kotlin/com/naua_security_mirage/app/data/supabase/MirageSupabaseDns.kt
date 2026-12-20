package com.naua_security_mirage.app.data.supabase

import okhttp3.ConnectionPool
import okhttp3.Dns
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.dnsoverhttps.DnsOverHttps
import java.io.IOException
import java.net.ConnectException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

private const val SUPABASE_FALLBACK_HOST = "orwwaptbxmwxvfwfqavc.supabase.co"

/**
 * Shared Supabase DNS/DoH/HTTP1.1 resilience layer used identically by both
 * Android and Windows Desktop clients.
 */
object MirageSupabaseDns {
    private val fallbackAddresses: List<InetAddress> by lazy {
        listOf("8.47.69.8", "8.6.112.8").map { InetAddress.getByName(it) }
    }

    private val dohClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(2, TimeUnit.SECONDS)
            .readTimeout(2, TimeUnit.SECONDS)
            .build()
    }

    private val dohProviders: List<Dns> by lazy {
        listOf(
            // Google DoH first: Cloudflare DoH is frequently throttled/blocked on RU ISPs.
            DnsOverHttps.Builder()
                .client(dohClient)
                .url("https://dns.google/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByName("8.8.8.8"),
                    InetAddress.getByName("8.8.4.4")
                )
                .build(),
            DnsOverHttps.Builder()
                .client(dohClient)
                .url("https://cloudflare-dns.com/dns-query".toHttpUrl())
                .bootstrapDnsHosts(
                    InetAddress.getByName("1.1.1.1"),
                    InetAddress.getByName("1.0.0.1")
                )
                .build()
        )
    }

    val dns: Dns by lazy {
        object : Dns {
            private val nextAddress = AtomicInteger()

            override fun lookup(hostname: String): List<InetAddress> {
                if (hostname == SUPABASE_FALLBACK_HOST) {
                    val shift = nextAddress.getAndIncrement() % fallbackAddresses.size
                    return fallbackAddresses.drop(shift) + fallbackAddresses.take(shift)
                }
                try {
                    val system = Dns.SYSTEM.lookup(hostname)
                    if (system.isNotEmpty()) {
                        return system.sortedBy { if (it is Inet4Address) 0 else 1 }
                    }
                } catch (_: Exception) {
                }
                val doh = resolveHostDoh(hostname)
                if (doh.isNotEmpty()) return doh
                throw UnknownHostException(hostname)
            }
        }
    }

    fun resolveHostDoh(host: String): List<InetAddress> {
        for (provider in dohProviders) {
            try {
                val addresses = provider.lookup(host)
                if (addresses.isNotEmpty()) {
                    return addresses.sortedBy { if (it is Inet4Address) 0 else 1 }
                }
            } catch (_: Exception) {
            }
        }
        return emptyList()
    }
}

fun OkHttpClient.Builder.forMirageSupabase(): OkHttpClient.Builder =
    protocols(listOf(Protocol.HTTP_1_1))
        .dns(MirageSupabaseDns.dns)
        .connectionPool(ConnectionPool(0, 1, TimeUnit.SECONDS))
        .addInterceptor { chain ->
            try {
                chain.proceed(chain.request())
            } catch (e: IOException) {
                val retryable = e is SocketTimeoutException || e is ConnectException
                if (retryable && chain.request().method == "GET") {
                    chain.proceed(chain.request())
                } else {
                    throw e
                }
            }
        }
