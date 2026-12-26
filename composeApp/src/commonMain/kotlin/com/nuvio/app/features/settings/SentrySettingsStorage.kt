package com.nuvio.app.features.settings

import com.nuvio.app.core.storage.PreferenceStorage

internal object SentrySettingsStorage : PreferenceStorage("nuvio_sentry_settings") {
    private const val enabledKey = "enabled"

    fun loadEnabled(): Boolean? = store.getBoolean(enabledKey)

    fun saveEnabled(enabled: Boolean) {
        store.putBoolean(enabledKey, enabled)
    }
}
