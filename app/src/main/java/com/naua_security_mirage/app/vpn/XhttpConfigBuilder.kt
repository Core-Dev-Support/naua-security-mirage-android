package com.naua_security_mirage.app.vpn

import com.google.gson.JsonObject

/**
 * Pure JVM builder and sanitizer for Xray-core XHTTP `extra` / `xmux` settings.
 *
 * Schema note for Xray-core 26.6.27+:
 * - `maxConnections` and `maxConcurrency` are mutually exclusive inside `xmux`;
 *   setting both to non-zero values causes Xray-core to fail with:
 *   `infra/conf: maxConnections cannot be specified together with maxConcurrency`.
 */
object XhttpConfigBuilder {

    const val DEFAULT_SC_MAX_BUFFERED_POSTS = 60
    const val DEFAULT_SC_MAX_EACH_POST_BYTES = "1000000"
    const val DEFAULT_MAX_CONCURRENCY = 8
    const val DEFAULT_C_MAX_REUSE_TIMES = 32
    const val DEFAULT_H_MAX_REQUEST_TIMES = 400
    const val DEFAULT_H_MAX_REUSABLE_SECS = 900
    const val DEFAULT_H_KEEP_ALIVE_PERIOD_SEC = 15

    fun buildXmux(): JsonObject = JsonObject().apply {
        addProperty("maxConcurrency", DEFAULT_MAX_CONCURRENCY)
        addProperty("cMaxReuseTimes", DEFAULT_C_MAX_REUSE_TIMES)
        addProperty("hMaxRequestTimes", DEFAULT_H_MAX_REQUEST_TIMES)
        addProperty("hMaxReusableSecs", DEFAULT_H_MAX_REUSABLE_SECS)
        addProperty("hKeepAlivePeriod", DEFAULT_H_KEEP_ALIVE_PERIOD_SEC)
    }

    fun buildExtra(): JsonObject = JsonObject().apply {
        addProperty("scMaxBufferedPosts", DEFAULT_SC_MAX_BUFFERED_POSTS)
        addProperty("scMaxEachPostBytes", DEFAULT_SC_MAX_EACH_POST_BYTES)
        add("xmux", buildXmux())
    }

    /**
     * Ensures an existing `xmux` object does not specify both `maxConnections`
     * and `maxConcurrency`, preventing Xray-core config rejection.
     */
    fun sanitizeXmux(xmux: JsonObject): JsonObject {
        if (xmux.has("maxConcurrency") && xmux.has("maxConnections")) {
            xmux.remove("maxConnections")
        }
        return xmux
    }
}
