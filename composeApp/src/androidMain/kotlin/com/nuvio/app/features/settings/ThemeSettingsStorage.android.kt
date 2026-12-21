package com.nuvio.app.features.settings

import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat

internal actual fun defaultDesktopLanguage(): String? = null

internal actual fun applyPlatformLanguage(languageCode: String) {
    if (languageCode.equals("device", ignoreCase = true)) {
        AppCompatDelegate.setApplicationLocales(LocaleListCompat.getEmptyLocaleList())
    } else {
        AppCompatDelegate.setApplicationLocales(
            LocaleListCompat.forLanguageTags(languageCode),
        )
    }
}
