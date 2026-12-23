package com.naua_security_mirage.app.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VlessServerTest {
    @Test
    fun parsesXhttpRealityParametersWithoutDroppingTransport() {
        val link = "vless://11111111-1111-1111-1111-111111111111@example.com:3443" +
            "?type=xhttp&security=reality&pbk=public-key&fp=chrome" +
            "&sni=cdn.example&sid=abcd&spx=%2F&path=%2FwidgetComponent.js" +
            "&host=cdn.example&mode=packet-up#Node"

        val server = VlessServer.fromUri(link)

        assertNotNull(server)
        assertEquals("xhttp", server!!.network)
        assertEquals("reality", server.security)
        assertEquals("/widgetComponent.js", server.path)
        assertEquals("cdn.example", server.host)
        assertEquals("packet-up", server.mode)
        assertEquals("abcd", server.shortId)
        assertTrue(server.toVlessUri().contains("path=%2FwidgetComponent.js"))
    }

    @Test
    fun parsesRealityTcpFlowAndSpiderPath() {
        val link = "vless://22222222-2222-2222-2222-222222222222@example.com:443" +
            "?type=tcp&security=reality&pbk=key&sni=example.org&sid=1234" +
            "&spx=%2F&flow=xtls-rprx-vision#France"

        val server = VlessServer.fromUri(link)

        assertNotNull(server)
        assertEquals("tcp", server!!.network)
        assertEquals("/", server.path)
        assertEquals("xtls-rprx-vision", server.flow)
        assertEquals("1234", server.shortId)
    }

    @Test
    fun parsesHysteria2UriWithTrailingSlashBeforeQuery() {
        val link = "hysteria2://password123@nl1.example.org:25752/?insecure=1&pinSHA256=abcdef1234#NL"
        val server = VlessServer.fromUri(link)

        assertNotNull(server)
        assertEquals("nl1.example.org", server!!.address)
        assertEquals(25752, server.port)
        assertEquals("hysteria2", server.protocol)
        assertEquals("abcdef1234", server.pinSha256)
    }

    @Test
    fun parsesHysteria2UriAndSerializesCorrectly() {
        val link = "hysteria2://password123@example.com:8443?sni=hy2.example.com&insecure=1&obfs=salamander&obfs-password=mysecret&pinSHA256=abcdef1234#SwissNode"

        val server = VlessServer.fromUri(link)

        assertNotNull(server)
        assertEquals("hysteria2", server!!.protocol)
        assertEquals("password123", server.uuid)
        assertEquals("example.com", server.address)
        assertEquals(8443, server.port)
        assertEquals("hy2.example.com", server.serverName)
        assertEquals("hy2.example.com", server.host)
        assertTrue(server.isHysteria2)
        assertTrue(server.insecure)
        assertEquals("salamander", server.obfs)
        assertEquals("mysecret", server.obfsPassword)
        assertEquals("abcdef1234", server.pinSha256)
        assertEquals("SwissNode", server.tag)

        val serialized = server.toVlessUri()
        assertTrue(serialized.startsWith("hysteria2://password123@example.com:8443"))
        assertTrue(serialized.contains("sni=hy2.example.com"))
        assertTrue(serialized.contains("insecure=1"))
        assertTrue(serialized.contains("obfs=salamander"))
        assertTrue(serialized.contains("obfs-password=mysecret"))
        assertTrue(serialized.contains("pinSHA256=abcdef1234"))
        assertTrue(serialized.endsWith("#SwissNode"))
    }

    @Test
    fun parsesHy2ShortAliasUri() {
        val link = "hy2://mypass@192.0.2.1:443?sni=cdn.example.org#ShortHy2"

        val server = VlessServer.fromUri(link)

        assertNotNull(server)
        assertEquals("hysteria2", server!!.protocol)
        assertTrue(server.isHysteria2)
        assertEquals("mypass", server.uuid)
        assertEquals("192.0.2.1", server.address)
        assertEquals(443, server.port)
        assertEquals("cdn.example.org", server.serverName)
        assertEquals("cdn.example.org", server.host)
        assertEquals("ShortHy2", server.tag)
    }

    @Test
    fun parsesIpv6AddressWithPortCorrectly() {
        val link = "vless://33333333-3333-3333-3333-333333333333@[2001:db8::1]:8443?type=tcp#Ipv6Node"
        val server = VlessServer.fromUri(link)
        assertNotNull(server)
        assertEquals("2001:db8::1", server!!.address)
        assertEquals(8443, server.port)
        assertEquals("Ipv6Node", server.tag)
    }

    @Test
    fun parsesHysteria2EncodedAuthPlusPasswordAndFallbackParams() {
        val fakePin = "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99:" +
            "AA:BB:CC:DD:EE:FF:00:11:22:33:44:55:66:77:88:99"
        val link = "hysteria2://user%3Apass%2B1%40test@hy.example.com:20000-20010/" +
            "?pcs=$fakePin&pinSHA256=&obfs-password=ab%2Bcd+ef&obfs=salamander" +
            "&sni=&insecure=true#Encoded"

        val server = VlessServer.fromUri(link)

        assertNotNull(server)
        assertEquals("user:pass+1@test", server!!.uuid)
        assertEquals("hy.example.com", server.address)
        assertEquals(20000, server.port)
        assertEquals("hy.example.com", server.serverName)
        assertTrue(server.insecure)
        assertEquals("salamander", server.obfs)
        assertEquals("ab+cd+ef", server.obfsPassword)
        assertEquals(fakePin.replace(":", ""), server.pinSha256)

        val roundTrip = VlessServer.fromUri(server.toShareUri())
        assertNotNull(roundTrip)
        assertEquals("user:pass+1@test", roundTrip!!.uuid)
        assertEquals("ab+cd+ef", roundTrip.obfsPassword)
        assertEquals(server.pinSha256, roundTrip.pinSha256)
    }

    @Test
    fun parsesHysteria2MportWhenNoAuthorityPortPresent() {
        val link = "hy2://dummyauth123456@hy.example.com/?mport=25050-25060&obfs=salamander&obfs-password=secretpw#Mport"
        val server = VlessServer.fromUri(link)
        assertNotNull(server)
        assertEquals("hy.example.com", server!!.address)
        assertEquals(25050, server.port)
        assertEquals("salamander", server.obfs)
        assertEquals("secretpw", server.obfsPassword)
    }

    @Test
    fun rejectsTrojanScheme() {
        val link = "trojan://password@example.com:443#TrojanNode"
        val server = VlessServer.fromUri(link)
        org.junit.Assert.assertNull(server)
    }
}
