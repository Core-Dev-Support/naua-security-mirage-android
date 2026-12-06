package com.naua_security_mirage.app.util

import android.content.Context
import android.content.res.Configuration
import com.naua_security_mirage.app.data.repository.SettingsRepository
import java.util.Locale

/**
 * Returns a Context whose resources match the app's selected language on all Android versions
 * (including Services and Workers on Android 6-12 where AppCompatDelegate does not wrap Context).
 */
fun Context.localizedForAppLanguage(): Context {
    val lang = SettingsRepository(this).appLanguage
    val locale = Locale(lang)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    return createConfigurationContext(config)
}
