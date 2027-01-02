package com.naua_security_mirage.app.ui

import java.util.Locale

/**
 * Pure JVM helper for normalizing paid and free server names, country codes,
 * and region keys displayed inside the unified server card and server picker sheet.
 */
object ServerDisplayInfo {

    /**
     * Strips leading flag emojis (regional indicator pairs) and surrounding whitespace
     * so labels like "🇫🇮 Финляндия" become "Финляндия".
     */
    fun stripFlagEmoji(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val sb = StringBuilder()
        var skippingPrefix = true
        var i = 0
        while (i < trimmed.length) {
            val cp = trimmed.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isRegionalIndicator = cp in 0x1F1E6..0x1F1FF
            val isGlobeOrMiscPrefix = cp == 0x1F310 || cp == 0x26A1 || cp == 0xFE0F || cp == 0x200D
            val isSpace = Character.isWhitespace(cp)
            if (skippingPrefix && (isRegionalIndicator || isGlobeOrMiscPrefix || isSpace)) {
                i += charCount
                continue
            }
            skippingPrefix = false
            sb.appendCodePoint(cp)
            i += charCount
        }
        return sb.toString().trim().ifEmpty { trimmed }
    }

    /**
     * Detects a known 2-letter uppercase country code from a free or paid server label.
     * Returns null for generic names like "Mirage Server #1" so the UI shows a globe icon.
     */
    fun knownCountryCodeOrNull(rawLabel: String, nodeId: String = "", flag: String = ""): String? {
        val idLower = nodeId.lowercase(Locale.ROOT)
        val flagLower = flag.lowercase(Locale.ROOT)
        val labelLower = rawLabel.lowercase(Locale.ROOT)
        val combined = "$idLower $flagLower $labelLower"

        return when {
            combined.contains("finland") || combined.contains("финлянд") || combined.contains("helsinki") ||
                flagLower == "fi" || idLower.contains("_fi") || rawLabel.contains("🇫🇮") -> "FI"
            combined.contains("netherland") || combined.contains("holland") || combined.contains("нидерланд") ||
                combined.contains("голланди") || combined.contains("amster") || combined.contains("france") ||
                combined.contains("франц") && nodeId.contains("france", ignoreCase = true) ||
                flagLower == "nl" || idLower.contains("_nl") || rawLabel.contains("🇳🇱") -> "NL"
            combined.contains("germany") || combined.contains("германи") || combined.contains("frankfurt") ||
                combined.contains("de4") || flagLower == "de" || idLower.contains("_de") || rawLabel.contains("🇩🇪") -> "DE"
            combined.contains("turkey") || combined.contains("турци") || combined.contains("istanbul") ||
                combined.contains("belarus") || combined.contains("беларус") ||
                flagLower == "tr" || idLower.contains("_tr") || rawLabel.contains("🇹🇷") -> "TR"
            combined.contains("france") || combined.contains("франци") || combined.contains("paris") ||
                flagLower == "fr" || rawLabel.contains("🇫🇷") -> "FR"
            combined.contains("poland") || combined.contains("польш") || combined.contains("warsaw") ||
                flagLower == "pl" || rawLabel.contains("🇵🇱") -> "PL"
            combined.contains("sweden") || combined.contains("швеци") || combined.contains("stockholm") ||
                flagLower == "se" || rawLabel.contains("🇸🇪") -> "SE"
            combined.contains("switzer") || combined.contains("швейцар") || combined.contains("zurich") ||
                flagLower == "ch" || rawLabel.contains("🇨🇭") -> "CH"
            combined.contains("usa") || combined.contains("united states") || combined.contains("сша") ||
                combined.contains("america") || flagLower == "us" || rawLabel.contains("🇺🇸") -> "US"
            combined.contains("britain") || combined.contains("великобрит") || combined.contains("london") ||
                combined.contains("united kingdom") || flagLower == "gb" || flagLower == "uk" || rawLabel.contains("🇬🇧") -> "GB"
            else -> null
        }
    }

    /**
     * Returns a compact 2-letter uppercase country code for a paid node.
     */
    fun countryCodeFor(nodeId: String, flag: String, label: String): String {
        knownCountryCodeOrNull(label, nodeId, flag)?.let { return it }
        val cleanFlag = flag.trim().uppercase(Locale.ROOT)
        if (cleanFlag.length == 2 && cleanFlag.all { it in 'A'..'Z' }) {
            return cleanFlag
        }
        val ascii = stripFlagEmoji(label).filter { it in 'A'..'Z' || it in 'a'..'z' }.uppercase(Locale.ROOT)
        return if (ascii.length >= 2) ascii.take(2) else "VP"
    }

    /**
     * Maps a 2-letter country code to a canonical region string key.
     */
    fun regionKeyFor(code: String): String = when (code.uppercase(Locale.ROOT)) {
        "FI" -> "fi"
        "NL" -> "nl"
        "DE" -> "de"
        "TR" -> "tr"
        "BY" -> "by"
        "US" -> "us"
        "FR" -> "fr"
        "GB" -> "gb"
        "PL" -> "pl"
        "CH" -> "ch"
        "SE" -> "se"
        else -> "default"
    }
}
