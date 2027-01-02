package com.naua_security_mirage.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ServerDisplayInfoTest {

    @Test
    fun stripFlagEmojiRemovesLeadingFlagAndSpaces() {
        assertEquals("Финляндия", ServerDisplayInfo.stripFlagEmoji("🇫🇮 Финляндия"))
        assertEquals("Нидерланды", ServerDisplayInfo.stripFlagEmoji("🇳🇱Нидерланды"))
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
    }

    @Test
    fun regionKeyMapsSupportedCodes() {
        assertEquals("fi", ServerDisplayInfo.regionKeyFor("FI"))
        assertEquals("nl", ServerDisplayInfo.regionKeyFor("nl"))
        assertEquals("de", ServerDisplayInfo.regionKeyFor("DE"))
        assertEquals("tr", ServerDisplayInfo.regionKeyFor("TR"))
        assertEquals("default", ServerDisplayInfo.regionKeyFor("US"))
    }
}
