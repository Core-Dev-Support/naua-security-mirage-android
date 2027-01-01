package com.naua_security_mirage.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object SessionJournal {

    data class Entry(
        val startedAt: Long,
        val node: String,
        val seconds: Long,
        val protocol: String = "",
        val isVip: Boolean? = null
    )

    private const val PREFS = "mirage_sessions"
    private const val KEY_ENTRIES = "sessions_json"
    private const val MAX_ENTRIES = 50

    private val COUNTRY_PATTERNS: List<Triple<Regex, String, String>> = listOf(
        Triple(Regex("""нидерланд|netherlands|\bnl\b""", RegexOption.IGNORE_CASE), "🇳🇱", "NL"),
        Triple(Regex("""турци|turkey|\btr\b""", RegexOption.IGNORE_CASE), "🇹🇷", "TR"),
        Triple(Regex("""герман|germany|\bde\b""", RegexOption.IGNORE_CASE), "🇩🇪", "DE"),
        Triple(Regex("""финлянд|finland|\bfi\b""", RegexOption.IGNORE_CASE), "🇫🇮", "FI"),
        Triple(Regex("""франц|france|\bfr\b""", RegexOption.IGNORE_CASE), "🇫🇷", "FR"),
        Triple(Regex("""беларус|belarus|\bby\b""", RegexOption.IGNORE_CASE), "🇧🇾", "BY"),
        Triple(Regex("""швейцар|switzerland|swiss|\bch\b""", RegexOption.IGNORE_CASE), "🇨🇭", "CH"),
        Triple(Regex("""сша|usa|united states|\bus\b""", RegexOption.IGNORE_CASE), "🇺🇸", "US"),
        Triple(Regex("""великобрит|united kingdom|\buk\b|\bgb\b""", RegexOption.IGNORE_CASE), "🇬🇧", "GB"),
        Triple(Regex("""польш|poland|\bpl\b""", RegexOption.IGNORE_CASE), "🇵🇱", "PL"),
        Triple(Regex("""швец|sweden|\bse\b""", RegexOption.IGNORE_CASE), "🇸🇪", "SE")
    )

    private val VIP_NODE_KEYWORDS = listOf(
        "vip", "нидерланд", "турци", "герман", "финлянд", "франц", "швейцар", "беларус",
        "netherlands", "turkey", "germany", "finland", "france", "switzerland", "belarus"
    )

    private val FLAG_TO_CODE = mapOf(
        "🇳🇱" to "NL",
        "🇹🇷" to "TR",
        "🇩🇪" to "DE",
        "🇫🇮" to "FI",
        "🇫🇷" to "FR",
        "🇧🇾" to "BY",
        "🇨🇭" to "CH",
        "🇺🇸" to "US",
        "🇬🇧" to "GB",
        "🇵🇱" to "PL",
        "🇸🇪" to "SE"
    )

    fun add(
        context: Context,
        nodeTag: String,
        seconds: Long,
        protocol: String = "",
        isVip: Boolean? = null
    ) {
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val list = readEntries(prefs.getString(KEY_ENTRIES, null)).toMutableList()
            list.add(
                0,
                Entry(
                    startedAt = System.currentTimeMillis() - seconds.coerceAtLeast(0L) * 1000L,
                    node = nodeTag.take(64),
                    seconds = seconds.coerceAtLeast(0L),
                    protocol = protocol.trim().take(24),
                    isVip = isVip
                )
            )
            while (list.size > MAX_ENTRIES) list.removeAt(list.size - 1)
            val array = JSONArray()
            for (entry in list) {
                val obj = JSONObject()
                    .put("at", entry.startedAt)
                    .put("node", entry.node)
                    .put("sec", entry.seconds)
                if (entry.protocol.isNotBlank()) obj.put("proto", entry.protocol)
                if (entry.isVip != null) obj.put("vip", entry.isVip)
                array.put(obj)
            }
            prefs.edit().putString(KEY_ENTRIES, array.toString()).apply()
        } catch (_: Throwable) {
        }
    }

    fun list(context: Context): List<Entry> {
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            readEntries(prefs.getString(KEY_ENTRIES, null))
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun clear(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            prefs.edit().remove(KEY_ENTRIES).apply()
        } catch (_: Throwable) {
        }
    }

    fun detectNodeFlag(node: String): String {
        val leading = extractLeadingFlag(node)
        if (leading != null) return leading
        val match = COUNTRY_PATTERNS.firstOrNull { it.first.containsMatchIn(node) }
        return match?.second ?: "🌐"
    }

    fun stripLeadingFlag(node: String): String {
        val trimmed = node.trim()
        val leading = extractLeadingFlag(trimmed)
        if (leading != null) {
            val rest = trimmed.removePrefix(leading).trim()
            if (rest.isNotEmpty()) return rest
        }
        if (trimmed.startsWith("🌐")) {
            val rest = trimmed.removePrefix("🌐").trim()
            if (rest.isNotEmpty()) return rest
        }
        return trimmed
    }

    fun inferIsVip(entry: Entry): Boolean {
        if (entry.isVip != null) return entry.isVip
        val lower = entry.node.lowercase()
        if (lower.contains("бесплат") || lower.contains("free")) return false
        return VIP_NODE_KEYWORDS.any { lower.contains(it) }
    }

    fun shortNodeLabel(entry: Entry): String {
        val flag = detectNodeFlag(entry.node)
        val matched = COUNTRY_PATTERNS.firstOrNull { it.first.containsMatchIn(entry.node) }
        if (matched != null) return "${matched.second} ${matched.third}"
        val flagCode = FLAG_TO_CODE[flag]
        if (flagCode != null) return "$flag $flagCode"
        if (!inferIsVip(entry)) return "🌐 FREE"
        val clean = stripLeadingFlag(entry.node).take(6).trim().ifEmpty { "VIP" }
        return "$flag $clean"
    }

    fun topNodeLabel(entries: List<Entry>): String {
        if (entries.isEmpty()) return "—"
        return entries.groupingBy { shortNodeLabel(it) }.eachCount()
            .maxByOrNull { it.value }?.key ?: "—"
    }

    fun formatCompactDuration(seconds: Long, hUnit: String, mUnit: String, sUnit: String): String {
        val safe = seconds.coerceAtLeast(0L)
        val h = safe / 3600L
        val m = (safe % 3600L) / 60L
        return when {
            h > 0 && m > 0 -> "$h$hUnit $m$mUnit"
            h > 0 -> "$h$hUnit"
            m > 0 -> "$m$mUnit"
            else -> "$safe$sUnit"
        }
    }

    private fun extractLeadingFlag(node: String): String? {
        val trimmed = node.trimStart()
        if (trimmed.isEmpty()) return null
        val first = trimmed.codePointAt(0)
        val firstLen = Character.charCount(first)
        if (first in 0x1F1E6..0x1F1FF && trimmed.length > firstLen) {
            val second = trimmed.codePointAt(firstLen)
            if (second in 0x1F1E6..0x1F1FF) {
                return trimmed.substring(0, firstLen + Character.charCount(second))
            }
        }
        return null
    }

    private fun readEntries(raw: String?): List<Entry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val obj = array.optJSONObject(i) ?: return@mapNotNull null
                Entry(
                    startedAt = obj.optLong("at", 0L),
                    node = obj.optString("node", ""),
                    seconds = obj.optLong("sec", 0L),
                    protocol = obj.optString("proto", ""),
                    isVip = if (obj.has("vip")) obj.optBoolean("vip") else null
                )
            }.filter { it.startedAt > 0 }
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
