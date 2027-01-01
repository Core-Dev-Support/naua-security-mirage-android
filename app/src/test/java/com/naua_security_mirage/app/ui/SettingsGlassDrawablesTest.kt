package com.naua_security_mirage.app.ui

import com.naua_security_mirage.app.ui.view.SettingsCardVariant
import com.naua_security_mirage.app.ui.view.SettingsIconCategory
import com.naua_security_mirage.app.ui.view.SettingsIconTileDrawable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsGlassDrawablesTest {

    @Test
    fun allIconCategoriesHaveVisibleDarkAndLightColors() {
        val categories = SettingsIconCategory.values()
        assertTrue("Expected at least 10 settings icon categories", categories.size >= 10)

        for (cat in categories) {
            val colors = listOf(
                "darkStart" to cat.darkStart,
                "darkEnd" to cat.darkEnd,
                "darkBorder" to cat.darkBorder,
                "darkIcon" to cat.darkIcon,
                "lightStart" to cat.lightStart,
                "lightEnd" to cat.lightEnd,
                "lightBorder" to cat.lightBorder,
                "lightIcon" to cat.lightIcon
            )
            for ((name, color) in colors) {
                val alpha = (color ushr 24) and 0xFF
                assertTrue("${cat.name}.$name must be visible (alpha=$alpha)", alpha > 0)
            }
        }
    }

    @Test
    fun cardVariantsContainAllExpectedStyles() {
        val names = SettingsCardVariant.values().map { it.name }.toSet()
        assertEquals(
            setOf("NORMAL", "HIGHLIGHTED", "CTA", "DANGER_CTA", "DIALOG"),
            names
        )
    }

    @Test
    fun inactiveIconTintConstantsAreVisible() {
        val darkAlpha = (SettingsIconTileDrawable.INACTIVE_ICON_DARK ushr 24) and 0xFF
        val lightAlpha = (SettingsIconTileDrawable.INACTIVE_ICON_LIGHT ushr 24) and 0xFF
        assertTrue("INACTIVE_ICON_DARK must be visible", darkAlpha > 0)
        assertTrue("INACTIVE_ICON_LIGHT must be visible", lightAlpha > 0)
    }
}
