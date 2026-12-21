package com.nuvio.app.features.streams

import com.nuvio.app.features.player.PlayerSettingsUiState

object StreamAutoPlayPolicy {
    fun isEffectivelyEnabled(settings: PlayerSettingsUiState): Boolean {
        if (settings.streamReuseLastLinkEnabled) return true
        if (settings.streamAutoPlayReuseBingeGroup && settings.streamAutoPlayPreferBingeGroup) return true

        return shouldStartDirectPlayback(false, settings.streamAutoPlayMode, settings.streamAutoPlayRegex, null)
    }

    fun isRegexSelectionConfigured(regexPattern: String): Boolean =
        com.nuvio.app.features.streams.isRegexSelectionConfigured(regexPattern)
}
