package com.nuvio.app.features.player

fun captureEngineSwitchAudio(
    controllerTracks: List<AudioTrack>,
    audioTracks: List<AudioTrack>,
    selectedAudioIndex: Int,
): AudioTrack? {
    return controllerTracks.firstOrNull { it.isSelected }
        ?: controllerTracks.getOrNull(selectedAudioIndex)
        ?: audioTracks.firstOrNull { it.index == selectedAudioIndex }
        ?: audioTracks.firstOrNull { it.isSelected }
}

fun captureEngineSwitchPreference(
    audio: AudioTrack?,
    selectedAddonSubtitle: AddonSubtitle?,
    isUserExplicitSubtitleSelection: Boolean,
    selectedSubtitleIndex: Int,
    subtitleTracks: List<SubtitleTrack>,
    controllerSubtitles: () -> List<SubtitleTrack>,
): PersistedPlayerTrackPreference? {
    val preference = PersistedPlayerTrackPreference().withAudio(audio)
    selectedAddonSubtitle?.let {
        return preference.withAddonSubtitle(it, itemId = null)
    }
    if (isUserExplicitSubtitleSelection && selectedSubtitleIndex < 0) {
        return preference.withInternalSubtitle(null)
    }
    val controllerTracks = controllerSubtitles()
    val selected = controllerTracks.firstOrNull { it.isSelected }
        ?: controllerTracks.getOrNull(selectedSubtitleIndex)
        ?: subtitleTracks.firstOrNull { it.index == selectedSubtitleIndex }
        ?: subtitleTracks.firstOrNull { it.isSelected }
    if (selected != null) return preference.withInternalSubtitle(selected)
    return preference.takeIf { audio != null }
}

sealed interface AudioCarryOver {
    data object Pending : AudioCarryOver
    data object Skipped : AudioCarryOver
    data class Selected(val track: AudioTrack) : AudioCarryOver
}

fun audioCarryOver(
    preference: PersistedPlayerTrackPreference,
    tracks: List<AudioTrack>,
): AudioCarryOver {
    if (tracks.isEmpty()) return AudioCarryOver.Pending
    val track = findCarriedOverAudioTrack(tracks, preference) ?: return AudioCarryOver.Skipped
    return AudioCarryOver.Selected(track)
}

sealed interface SubtitleCarryOver {
    data object Disabled : SubtitleCarryOver
    data object Pending : SubtitleCarryOver
    data object Skipped : SubtitleCarryOver
    data class External(val subtitle: AddonSubtitle) : SubtitleCarryOver
    data class Embedded(val track: SubtitleTrack) : SubtitleCarryOver
}

fun subtitleCarryOver(
    preference: PersistedPlayerTrackPreference,
    subtitleTracks: List<SubtitleTrack>,
    addonSubtitles: List<AddonSubtitle>,
    loadingAddons: Boolean,
): SubtitleCarryOver = when (preference.subtitleType) {
    PersistedSubtitleSelectionType.DISABLED -> SubtitleCarryOver.Disabled
    PersistedSubtitleSelectionType.ADDON ->
        findPersistedAddonSubtitle(addonSubtitles, preference)?.let { SubtitleCarryOver.External(it) }
            ?: if (loadingAddons) SubtitleCarryOver.Pending else SubtitleCarryOver.Skipped
    PersistedSubtitleSelectionType.INTERNAL ->
        findCarriedOverSubtitleTrack(subtitleTracks, preference)?.let { SubtitleCarryOver.Embedded(it) }
            ?: if (subtitleTracks.isEmpty()) SubtitleCarryOver.Pending else SubtitleCarryOver.Skipped
    else -> SubtitleCarryOver.Skipped
}

/**
 * Finds the audio track of the new engine that corresponds to the captured one. Track ids are
 * engine specific (libmpv numeric ids, ExoPlayer format ids), so the match is by label and
 * language, like the persisted preference restore.
 */
private fun findCarriedOverAudioTrack(
    tracks: List<AudioTrack>,
    preference: PersistedPlayerTrackPreference,
): AudioTrack? {
    val targetName = preference.audioName?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    val targetLanguage = preference.audioLanguage?.trim()?.takeIf { it.isNotBlank() }

    if (targetName != null) {
        tracks.firstOrNull { track ->
            track.label.trim().lowercase() == targetName &&
                (targetLanguage == null || audioTrackMatchesLanguage(track, targetLanguage))
        }?.let { return it }
    }
    if (targetName != null) {
        tracks.firstOrNull { track -> track.label.trim().lowercase() == targetName }?.let { return it }
    }
    if (targetLanguage != null) {
        findPersistedAudioTrackIndex(tracks, preference.copy(audioTrackId = null))
            .takeIf { it >= 0 }
            ?.let { index -> tracks.firstOrNull { it.index == index } }
            ?.let { return it }
        tracks.firstOrNull { track -> audioTrackMatchesLanguage(track, targetLanguage) }?.let { return it }
    }
    return null
}

/**
 * Finds the subtitle track of the new engine that corresponds to the captured one.
 */
private fun findCarriedOverSubtitleTrack(
    tracks: List<SubtitleTrack>,
    preference: PersistedPlayerTrackPreference,
): SubtitleTrack? {
    // The track id is only meaningful within the engine that reported it.
    val effectivePreference = preference.copy(subtitleTrackId = null)
    findPersistedSubtitleTrackIndex(tracks, effectivePreference)
        .takeIf { it >= 0 }
        ?.let { index -> tracks.firstOrNull { it.index == index } }
        ?.let { return it }
    findPersistedSubtitleTrackIndex(tracks, effectivePreference.copy(subtitleIsForced = null))
        .takeIf { it >= 0 }
        ?.let { index -> tracks.firstOrNull { it.index == index } }
        ?.let { return it }
    // Last resort: the same label.
    val targetName = preference.subtitleName?.trim()?.lowercase()?.takeIf { it.isNotBlank() }
    if (targetName != null) {
        tracks.firstOrNull { track -> track.label.trim().lowercase() == targetName }?.let { return it }
    }
    return null
}
