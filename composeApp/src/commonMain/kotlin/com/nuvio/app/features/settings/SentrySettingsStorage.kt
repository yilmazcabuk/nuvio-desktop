package com.nuvio.app.features.settings

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.isIos

internal expect object SentrySettingsPlatform {
    val crashReportsSupported: Boolean
    val usesDesktopCopy: Boolean
}

internal object SentrySettingsStorage : PreferenceStorage("nuvio_sentry_settings") {
    private val enabledKey = if (isIos) "sentry_enabled" else "enabled"

    fun loadEnabled(): Boolean? = store.getBoolean(enabledKey)

    fun saveEnabled(enabled: Boolean) {
        store.putBoolean(enabledKey, enabled)
    }
}
