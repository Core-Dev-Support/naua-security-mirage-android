package com.naua_security_mirage.app.vpn

import com.naua_security_mirage.app.data.model.VlessServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Hysteria2ConfigBuilderTest {

    @Test
    fun buildsXray45cf2898CompliantHysteria2OutboundWithSalamander() {
        val dummyPin = "aa:bb:cc:dd:ee:ff:00:11:22:33:44:55:66:77:88:99:" +
            "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        val server = VlessServer(
            id = "hy2-test",
            tag = "Test Hy2",
            address = "node.example.com",
            port = 25051,
            uuid = "dummy-auth-12345",
            network = "hysteria",
            security = "tls",
            serverName = "node.example.com",
            protocol = "hysteria2",
            insecure = true,
            obfs = "salamander",
            obfsPassword = "dummy-obfs-password1",
            pinSha256 = dummyPin
        )

        val outbound = Hysteria2ConfigBuilder.buildOutbound(server, "203.0.113.10")

        assertEquals("proxy", outbound.get("tag").asString)
        assertEquals("hysteria", outbound.get("protocol").asString)

        val settings = outbound.getAsJsonObject("settings")
        assertEquals(2, settings.get("version").asInt)
        assertEquals("203.0.113.10", settings.get("address").asString)
        assertEquals(25051, settings.get("port").asInt)

        val stream = outbound.getAsJsonObject("streamSettings")
        assertEquals("hysteria", stream.get("network").asString)
        assertEquals("tls", stream.get("security").asString)

        val tls = stream.getAsJsonObject("tlsSettings")
        assertFalse("allowInsecure must never be emitted for Xray 45cf2898ab12+", tls.has("allowInsecure"))
        assertEquals("node.example.com", tls.get("serverName").asString)
        assertEquals("h3", tls.getAsJsonArray("alpn").get(0).asString)
        assertEquals(
            dummyPin.replace(":", "").lowercase(),
            tls.get("pinnedPeerCertSha256").asString
        )

        val hy = stream.getAsJsonObject("hysteriaSettings")
        assertEquals(2, hy.get("version").asInt)
        assertEquals("dummy-auth-12345", hy.get("auth").asString)
        assertEquals(60, hy.get("udpIdleTimeout").asInt)
        assertFalse("obfs must live in finalmask.udp, not hysteriaSettings", hy.has("obfs"))
        assertFalse("obfsPassword is removed in Xray 45cf2898ab12+", hy.has("obfsPassword"))

        val finalmask = stream.getAsJsonObject("finalmask")
        val quic = finalmask.getAsJsonObject("quicParams")
        assertEquals("bbr", quic.get("congestion").asString)
        assertEquals("standard", quic.get("bbrProfile").asString)
        assertEquals(10, quic.get("keepAlivePeriod").asInt)
        assertEquals(30, quic.get("maxIdleTimeout").asInt)
        assertTrue(quic.get("disablePathMTUDiscovery").asBoolean)

        val udpMasks = finalmask.getAsJsonArray("udp")
        assertEquals(1, udpMasks.size())
        val mask = udpMasks.get(0).asJsonObject
        assertEquals("salamander", mask.get("type").asString)
        assertEquals(
            "dummy-obfs-password1",
            mask.getAsJsonObject("settings").get("password").asString
        )

        val summary = Hysteria2ConfigBuilder.redactedSummary(outbound, "1400")
        assertFalse("summary must not leak auth password", summary.contains("dummy-auth-12345"))
        assertFalse("summary must not leak obfs password", summary.contains("dummy-obfs-password1"))
        assertFalse("summary must not leak raw pin", summary.contains("aabbccddeeff"))
        assertTrue(summary.contains("finalmask=salamander(pwLen=20)"))
        assertTrue(summary.contains("quic=bbr(standard;ka=10s;idle=30s;pmtud=off)"))
        assertTrue(summary.contains("pinnedPeerCertSha256=present(len=64;"))
        assertTrue(summary.contains("mtu=1400"))
    }

    @Test
    fun omitsFinalMaskWhenObfsIsEmptyOrPasswordMissing() {
        val server = VlessServer(
            id = "hy2-plain",
            tag = "Plain Hy2",
            address = "hy.example.org",
            port = 443,
            uuid = "auth1234",
            network = "hysteria",
            security = "tls",
            serverName = "",
            protocol = "hysteria2",
            obfs = "salamander",
            obfsPassword = ""
        )

        val outbound = Hysteria2ConfigBuilder.buildOutbound(server)
        val stream = outbound.getAsJsonObject("streamSettings")
        val finalmask = stream.getAsJsonObject("finalmask")
        assertNotNull(finalmask)
        assertNull(finalmask.get("udp"))
        val quic = finalmask.getAsJsonObject("quicParams")
        assertEquals("bbr", quic.get("congestion").asString)
        assertEquals(10, quic.get("keepAlivePeriod").asInt)
        assertTrue(quic.get("disablePathMTUDiscovery").asBoolean)
        assertEquals("hy.example.org", stream.getAsJsonObject("tlsSettings").get("serverName").asString)
        assertNotNull(stream.getAsJsonObject("sockopt"))
    }
}
