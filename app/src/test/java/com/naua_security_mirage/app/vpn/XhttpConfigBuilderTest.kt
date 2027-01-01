package com.naua_security_mirage.app.vpn

import com.google.gson.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class XhttpConfigBuilderTest {

    @Test
    fun buildXmuxUsesConcurrencyWithoutMaxConnections() {
        val xmux = XhttpConfigBuilder.buildXmux()
        assertEquals(XhttpConfigBuilder.DEFAULT_MAX_CONCURRENCY, xmux.get("maxConcurrency").asInt)
        assertEquals(XhttpConfigBuilder.DEFAULT_C_MAX_REUSE_TIMES, xmux.get("cMaxReuseTimes").asInt)
        assertEquals(XhttpConfigBuilder.DEFAULT_H_MAX_REQUEST_TIMES, xmux.get("hMaxRequestTimes").asInt)
        assertEquals(XhttpConfigBuilder.DEFAULT_H_MAX_REUSABLE_SECS, xmux.get("hMaxReusableSecs").asInt)
        assertEquals(XhttpConfigBuilder.DEFAULT_H_KEEP_ALIVE_PERIOD_SEC, xmux.get("hKeepAlivePeriod").asInt)
        assertFalse(
            "maxConnections must not be set together with maxConcurrency",
            xmux.has("maxConnections")
        )
    }

    @Test
    fun buildExtraIncludesExpectedBufferingAndValidXmux() {
        val extra = XhttpConfigBuilder.buildExtra()
        assertEquals(XhttpConfigBuilder.DEFAULT_SC_MAX_BUFFERED_POSTS, extra.get("scMaxBufferedPosts").asInt)
        assertEquals(XhttpConfigBuilder.DEFAULT_SC_MAX_EACH_POST_BYTES, extra.get("scMaxEachPostBytes").asString)
        val xmux = extra.getAsJsonObject("xmux")
        assertTrue(xmux.has("maxConcurrency"))
        assertFalse(xmux.has("maxConnections"))
    }

    @Test
    fun sanitizeXmuxRemovesMaxConnectionsWhenMaxConcurrencyIsPresent() {
        val conflicting = JsonObject().apply {
            addProperty("maxConcurrency", 8)
            addProperty("maxConnections", 4)
            addProperty("hKeepAlivePeriod", 15)
        }
        val sanitized = XhttpConfigBuilder.sanitizeXmux(conflicting)
        assertEquals(8, sanitized.get("maxConcurrency").asInt)
        assertEquals(15, sanitized.get("hKeepAlivePeriod").asInt)
        assertFalse(sanitized.has("maxConnections"))
    }
}
