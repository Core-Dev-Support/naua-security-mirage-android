package com.naua_security_mirage.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionJournalTest {

    @Test
    fun detectNodeFlagHandlesEmojiAndCountryNames() {
        assertEquals("🇳🇱", SessionJournal.detectNodeFlag("🇳🇱 Нидерланды Hysteria 2"))
        assertEquals("🇹🇷", SessionJournal.detectNodeFlag("Турция XHTTP"))
        assertEquals("🇩🇪", SessionJournal.detectNodeFlag("Germany DE"))
        assertEquals("🇫🇮", SessionJournal.detectNodeFlag("Финляндия"))
        assertEquals("🌐", SessionJournal.detectNodeFlag("Бесплатный узел"))
    }

    @Test
    fun stripLeadingFlagRemovesLeadingEmojiCleanly() {
        assertEquals("Нидерланды", SessionJournal.stripLeadingFlag("🇳🇱 Нидерланды"))
        assertEquals("Бесплатный узел", SessionJournal.stripLeadingFlag("🌐 Бесплатный узел"))
        assertEquals("Турция", SessionJournal.stripLeadingFlag("Турция"))
        assertEquals("🇩🇪", SessionJournal.stripLeadingFlag("🇩🇪"))
    }

    @Test
    fun inferIsVipPrefersExplicitFlagThenFallsBackToNodeName() {
        val explicitFree = SessionJournal.Entry(1000L, "Нидерланды", 120L, isVip = false)
        assertFalse(SessionJournal.inferIsVip(explicitFree))

        val explicitVip = SessionJournal.Entry(1000L, "Custom Node", 120L, isVip = true)
        assertTrue(SessionJournal.inferIsVip(explicitVip))

        val legacyPaid = SessionJournal.Entry(1000L, "🇳🇱 Нидерланды Hysteria 2", 120L)
        assertTrue(SessionJournal.inferIsVip(legacyPaid))

        val legacyFree = SessionJournal.Entry(1000L, "Бесплатный США", 120L)
        assertFalse(SessionJournal.inferIsVip(legacyFree))
    }

    @Test
    fun shortAndTopNodeLabelsAggregateMostFrequent() {
        val entries = listOf(
            SessionJournal.Entry(1L, "🇳🇱 Нидерланды Hysteria 2", 600L, isVip = true),
            SessionJournal.Entry(2L, "Нидерланды XHTTP", 300L, isVip = true),
            SessionJournal.Entry(3L, "🇩🇪 Германия", 200L, isVip = true),
            SessionJournal.Entry(4L, "Бесплатный узел", 100L, isVip = false)
        )
        assertEquals("🇳🇱 NL", SessionJournal.shortNodeLabel(entries[0]))
        assertEquals("🌐 FREE", SessionJournal.shortNodeLabel(entries[3]))
        assertEquals("🇳🇱 NL", SessionJournal.topNodeLabel(entries))
        assertEquals("—", SessionJournal.topNodeLabel(emptyList()))
    }

    @Test
    fun formatCompactDurationFormatsHoursMinutesAndSeconds() {
        assertEquals("2ч 15м", SessionJournal.formatCompactDuration(8100L, "ч", "м", "с"))
        assertEquals("1ч", SessionJournal.formatCompactDuration(3600L, "ч", "м", "с"))
        assertEquals("36м", SessionJournal.formatCompactDuration(2160L, "ч", "м", "с"))
        assertEquals("42с", SessionJournal.formatCompactDuration(42L, "ч", "м", "с"))
        assertEquals("0с", SessionJournal.formatCompactDuration(-5L, "ч", "м", "с"))
    }
}
