package com.nuvio.app.features.updater

import com.nuvio.app.features.updater.application.UpdatePreferenceStore
import com.nuvio.app.features.updater.application.UpdatePreferences
import com.nuvio.app.features.updater.domain.UpdateChannel

internal val updatePreferences by lazy { createUpdatePreferences(AppUpdaterPlatform.currentVersionName) }

internal fun createUpdatePreferences(installedVersion: String) = UpdatePreferences(
    store = PlatformUpdatePreferences,
    installedVersion = installedVersion,
    singleChannel = AppUpdaterPlatform.hasSingleUpdateChannel,
    supported = AppUpdaterPlatform.isSupported,
)

private object PlatformUpdatePreferences : UpdatePreferenceStore {
    override fun savedChannel() = UpdateChannel.fromStoredValue(AppUpdaterPlatform.getUpdateChannel())

    override fun saveChannel(channel: UpdateChannel) {
        AppUpdaterPlatform.setUpdateChannel(channel.storedValue)
    }

    override var ignoredTag: String?
        get() = AppUpdaterPlatform.getIgnoredTag()
        set(value) = AppUpdaterPlatform.setIgnoredTag(value)
}

internal val UpdateChannel.storedValue: String
    get() = when (this) {
        UpdateChannel.STABLE -> "stable"
        UpdateChannel.BETA -> "beta"
        UpdateChannel.ALL_RELEASES -> "all"
    }

internal fun UpdateChannel.Companion.fromStoredValue(value: String?): UpdateChannel? =
    UpdateChannel.entries.firstOrNull { it.storedValue.equals(value, ignoreCase = true) }
