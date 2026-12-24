package com.naua_security_mirage.app.vpn

import org.junit.Assert.assertEquals
import org.junit.Test

class TrafficVerificationBudgetsTest {

    @Test
    fun hysteria2GetsPatientBudgetsOnWifi() {
        val b = TrafficVerificationBudgets.forTransport(isHysteria2 = true, isCellular = false)
        // Окно должно вместить провал первого холодного QUIC-дпала (~5-6.5 с)
        // и тёплый повторный (~0.5-2 с) в одной проверке.
        assertEquals(12_000, b.firstMs)
        assertEquals(5_000, b.secondMs)
    }

    @Test
    fun hysteria2GetsPatientBudgetsOnCellular() {
        val b = TrafficVerificationBudgets.forTransport(isHysteria2 = true, isCellular = true)
        assertEquals(12_000, b.firstMs)
        assertEquals(6_000, b.secondMs)
    }

    @Test
    fun tcpTransportKeepsExistingWifiBudgets() {
        val b = TrafficVerificationBudgets.forTransport(isHysteria2 = false, isCellular = false)
        assertEquals(3_000, b.firstMs)
        assertEquals(2_500, b.secondMs)
    }

    @Test
    fun tcpTransportKeepsExistingCellularBudgets() {
        val b = TrafficVerificationBudgets.forTransport(isHysteria2 = false, isCellular = true)
        assertEquals(5_000, b.firstMs)
        assertEquals(4_000, b.secondMs)
    }
}
