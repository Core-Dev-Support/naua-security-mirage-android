package com.naua_security_mirage.app.ui

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Guards XML drawables against pre-API-29 Android inflation crashes (e.g. Android 6.0-9.0 / API 23-28).
 *
 * On API <= 28, `GradientDrawable` throws `XmlPullParserException: <gradient> tag requires
 * 'gradientRadius' attribute with radial type` whenever `android:type="radial"` omits
 * `android:gradientRadius` (or mistakenly uses `android:radius`).
 */
class DrawableXmlCompatibilityTest {

    private fun resolveResDir(): File {
        val candidates = listOf(
            File("src/main/res"),
            File("app/src/main/res")
        )
        return candidates.firstOrNull { it.isDirectory }
            ?: error("Could not locate app/src/main/res from working dir ${File(".").canonicalPath}")
    }

    @Test
    fun allDrawableXmlsAreCompatibleWithMinSdk23() {
        val resDir = resolveResDir()
        val drawableDirs = resDir.listFiles { f ->
            f.isDirectory && (f.name == "drawable" || f.name.startsWith("drawable-"))
        }.orEmpty()
        assertTrue("Expected at least one drawable directory", drawableDirs.isNotEmpty())

        val violations = mutableListOf<String>()
        val gradientTagRegex = Regex("""<gradient\b([^>]*)/?>""", RegexOption.DOT_MATCHES_ALL)
        val angleAttrRegex = Regex("""android:angle="([^"]+)"""")
        val rippleTagRegex = Regex("""<ripple\b([^>]*)>""", RegexOption.DOT_MATCHES_ALL)

        for (dir in drawableDirs) {
            val isUnversionedDrawable = !Regex("""-v\d+\b""").containsMatchIn(dir.name)
            val xmlFiles = dir.listFiles { f -> f.isFile && f.extension == "xml" }.orEmpty()
            for (xml in xmlFiles) {
                val text = xml.readText()
                val rel = "${dir.name}/${xml.name}"

                for (match in gradientTagRegex.findAll(text)) {
                    val attrs = match.groupValues[1]
                    if (attrs.contains("""android:radius="""")) {
                        violations.add("$rel: <gradient> uses invalid android:radius instead of android:gradientRadius")
                    }
                    if (attrs.contains("""android:type="radial"""") &&
                        !attrs.contains("""android:gradientRadius="""")
                    ) {
                        violations.add("$rel: radial <gradient> is missing android:gradientRadius (crashes on Android <= 9 / API <= 28)")
                    }
                    val angleMatch = angleAttrRegex.find(attrs)
                    if (angleMatch != null) {
                        val angle = angleMatch.groupValues[1].toIntOrNull()
                        if (angle == null || angle < 0 || angle >= 360 || angle % 45 != 0) {
                            violations.add("$rel: <gradient> android:angle=\"${angleMatch.groupValues[1]}\" must be a multiple of 45 in 0..315 for Android <= 9")
                        }
                    }
                }

                for (match in rippleTagRegex.findAll(text)) {
                    val attrs = match.groupValues[1]
                    if (!attrs.contains("""android:color="""")) {
                        violations.add("$rel: <ripple> is missing android:color (crashes on Android <= 9)")
                    }
                }

                if (isUnversionedDrawable) {
                    if (text.contains("<aapt:attr")) {
                        violations.add("$rel: unversioned drawable uses <aapt:attr> which requires API 24+ (minSdk is 23)")
                    }
                    if (text.contains("""android:fillType="evenOdd"""")) {
                        violations.add("$rel: unversioned vector uses fillType=\"evenOdd\" which requires API 24+ (minSdk is 23)")
                    }
                }
            }
        }

        assertTrue(
            "Found Android minSdk 23-28 XML compatibility violations:\n" + violations.joinToString("\n"),
            violations.isEmpty()
        )
    }
}
