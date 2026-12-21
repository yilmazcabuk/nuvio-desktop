package com.nuvio.app.features.settings

import com.nuvio.app.core.diagnostics.SentryConfig

internal actual object SentrySettingsPlatform {
    actual val crashReportsSupported: Boolean = SentryConfig.DESKTOP_DSN.isNotBlank()
    actual val usesDesktopCopy: Boolean = true
}
