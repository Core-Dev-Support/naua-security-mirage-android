package com.naua_security_mirage.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerDisplayInfoTest {

    @Test
    fun stripFlagEmojiRemovesLeadingFlagAndSpaces() {
        assertEquals("Финляндия", ServerDisplayInfo.stripFlagEmoji("🇫🇮 Финляндия"))
        assertEquals("Нидерланды", ServerDisplayInfo.stripFlagEmoji("🇳🇱Нидерланды"))
        assertEquals("США", ServerDisplayInfo.stripFlagEmoji("🇺🇸 США"))
        assertEquals("Германия", ServerDisplayInfo.stripFlagEmoji("Германия"))
        assertEquals("Бесплатный", ServerDisplayInfo.stripFlagEmoji("🌐 Бесплатный"))
        assertEquals("", ServerDisplayInfo.stripFlagEmoji("   "))
    }

    @Test
    fun countryCodeMapsKnownNodes() {
        assertEquals("FI", ServerDisplayInfo.countryCodeFor("premium_finland", "finland", "🇫🇮 Финляндия"))
        assertEquals("NL", ServerDisplayInfo.countryCodeFor("premium_france", "netherlands", "Нидерланды"))
        assertEquals("DE", ServerDisplayInfo.countryCodeFor("premium_germany", "germany", "Германия"))
        assertEquals("TR", ServerDisplayInfo.countryCodeFor("premium_belarus", "turkey", "Турция"))
        assertEquals("PL", ServerDisplayInfo.countryCodeFor("custom_1", "pl", "Poland"))
        assertEquals("US", ServerDisplayInfo.knownCountryCodeOrNull("🇺🇸 США"))
        assertEquals("FR", ServerDisplayInfo.knownCountryCodeOrNull("🇫🇷 Франция"))
        assertEquals("GB", ServerDisplayInfo.knownCountryCodeOrNull("🇬🇧 Великобритания"))
        assertEquals("CH", ServerDisplayInfo.knownCountryCodeOrNull("🇨🇭 Швейцария"))
        assertEquals("SE", ServerDisplayInfo.knownCountryCodeOrNull("🇸🇪 Швеция"))
        assertNull(ServerDisplayInfo.knownCountryCodeOrNull("Mirage Server #1"))
    }

    @Test
    fun regionKeyMapsSupportedCodes() {
        assertEquals("fi", ServerDisplayInfo.regionKeyFor("FI"))
        assertEquals("nl", ServerDisplayInfo.regionKeyFor("nl"))
        assertEquals("de", ServerDisplayInfo.regionKeyFor("DE"))
        assertEquals("tr", ServerDisplayInfo.regionKeyFor("TR"))
        assertEquals("us", ServerDisplayInfo.regionKeyFor("US"))
        assertEquals("fr", ServerDisplayInfo.regionKeyFor("FR"))
        assertEquals("gb", ServerDisplayInfo.regionKeyFor("GB"))
        assertEquals("pl", ServerDisplayInfo.regionKeyFor("PL"))
        assertEquals("ch", ServerDisplayInfo.regionKeyFor("CH"))
        assertEquals("se", ServerDisplayInfo.regionKeyFor("SE"))
        assertEquals("default", ServerDisplayInfo.regionKeyFor("ZZ"))
    }
}
