package com.nuvio.app.features.player

internal enum class SubtitleOptionsRailEmptyContent {
    NONE,
    LOADING,
    NO_SUBTITLES,
}

internal fun subtitleTracksStructureKey(tracks: List<SubtitleTrack>): String =
    tracks.joinToString("\u0001") { track ->
        "${track.index}\u0000${track.id}\u0000${track.language}\u0000${track.label}\u0000${track.isForced}\u0000${track.formatBadge}"
    }

internal fun addonSubtitlesStructureKey(subtitles: List<AddonSubtitle>): String =
    subtitles.joinToString("\u0001") { subtitle ->
        "${subtitle.id}\u0000${subtitle.selectionKey}\u0000${subtitle.language}\u0000${subtitle.addonName}\u0000${subtitle.display}"
    }

internal fun subtitleOptionsRailEmptyContent(
    selectedLanguageKey: String,
    hasAvailableLanguages: Boolean,
    isLoadingAddonSubtitles: Boolean,
): SubtitleOptionsRailEmptyContent {
    if (selectedLanguageKey == SubtitleOffLanguageKey && hasAvailableLanguages) {
        return SubtitleOptionsRailEmptyContent.NONE
    }
    return if (isLoadingAddonSubtitles) {
        SubtitleOptionsRailEmptyContent.LOADING
    } else {
        SubtitleOptionsRailEmptyContent.NO_SUBTITLES
    }
}
