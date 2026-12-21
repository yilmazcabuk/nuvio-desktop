package com.nuvio.app.features.settings

import java.util.Locale

internal fun resolveDesktopAppLocale(
    languageCode: String,
    deviceLocale: Locale,
): Locale = if (languageCode.equals(AppLanguage.DEVICE.code, ignoreCase = true)) {
    deviceLocale
} else {
    Locale.forLanguageTag(languageCode)
}

private val deviceLocale = Locale.getDefault()

internal actual fun defaultDesktopLanguage(): String? = Locale.getDefault().toLanguageTag().takeIf { it.isNotBlank() }

internal actual fun applyPlatformLanguage(languageCode: String) {
    Locale.setDefault(resolveDesktopAppLocale(languageCode, deviceLocale))
}
