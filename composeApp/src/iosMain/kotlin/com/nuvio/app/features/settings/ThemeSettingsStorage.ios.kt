package com.nuvio.app.features.settings

import platform.Foundation.NSUserDefaults

internal actual fun defaultDesktopLanguage(): String? = null

internal actual fun applyPlatformLanguage(languageCode: String) {
    if (languageCode.equals("device", ignoreCase = true)) {
        NSUserDefaults.standardUserDefaults.removeObjectForKey("AppleLanguages")
        NSUserDefaults.standardUserDefaults.synchronize()
        return
    }
    val normalizedCode = languageCode
        .trim()
        .takeIf { it.isNotBlank() }
        ?: AppLanguage.ENGLISH.code
    NSUserDefaults.standardUserDefaults.setObject(
        listOf(normalizedCode),
        forKey = "AppleLanguages",
    )
    NSUserDefaults.standardUserDefaults.synchronize()
}
