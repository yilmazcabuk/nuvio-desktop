package com.nuvio.app.features.player

/**
 * Captures the currently selected audio/subtitle tracks before the playback engine switches, so
 * the selection can be restored on the new engine even though track ids and ordering differ.
 */
internal fun PlayerScreenRuntime.rememberCurrentTrackPreferenceForEngineSwitch(
    targetEngine: AndroidPlaybackEngine,
) {
    val audio = captureEngineSwitchAudio(playerController?.getAudioTracks().orEmpty(), audioTracks, selectedAudioIndex)
    val preference = captureEngineSwitchPreference(
        audio, selectedAddonSubtitle, isUserExplicitSubtitleSelection, selectedSubtitleIndex, subtitleTracks,
    ) { playerController?.getSubtitleTracks().orEmpty() }
    if (preference == null) {
        pendingEngineSwitchTrackPreference = null
        return
    }
    pendingEngineSwitchTrackPreference = PendingEngineSwitchTrackPreference(
        sourceIdentity = activePlaybackIdentity,
        capturedController = playerController,
        targetEngine = targetEngine,
        preference = preference,
        hasAudioSelection = audio != null,
        hasSubtitleSelection = preference.subtitleType != null,
    )
}

internal fun PlayerScreenRuntime.clearPendingEngineSwitchTrackPreference() {
    pendingEngineSwitchTrackPreference = null
}

/**
 * Re-applies the captured track selection on the engine that just took over; called from
 * [refreshTracks] as soon as the new engine exposes its track list.
 */
internal fun PlayerScreenRuntime.applyPendingEngineSwitchTrackPreference() {
    val pending = pendingEngineSwitchTrackPreference ?: return
    if (pending.sourceIdentity != activePlaybackIdentity) {
        clearPendingEngineSwitchTrackPreference()
        return
    }
    val controller = playerController ?: return
    if (controller === pending.capturedController) {
        // The engine the selection was captured on is still attached; the new one is not ready.
        return
    }
    val engine = controller.playbackEngine
    if (engine != null && engine != pending.targetEngine) {
        // Another engine took over: the carry-over does not apply.
        clearPendingEngineSwitchTrackPreference()
        return
    }

    var updated = pending
    if (!updated.audioApplied) {
        val selection = if (updated.hasAudioSelection) {
            audioCarryOver(updated.preference, audioTracks)
        } else AudioCarryOver.Skipped
        if (selection is AudioCarryOver.Selected) {
            controller.selectAudioTrack(selection.track.index)
            selectedAudioIndex = selection.track.index
            isUserExplicitAudioSelection = true
            preferredAudioSelectionApplied = true
        }
        if (selection != AudioCarryOver.Pending) updated = updated.copy(audioApplied = true)
    }
    if (!updated.subtitleApplied) {
        val selection = if (updated.hasSubtitleSelection) {
            subtitleCarryOver(updated.preference, subtitleTracks, addonSubtitles, isLoadingAddonSubtitles)
        } else SubtitleCarryOver.Skipped
        if (selection != SubtitleCarryOver.Pending) {
            applyCarriedOverSubtitleSelection(controller, selection)
            updated = updated.copy(subtitleApplied = true)
        }
    }

    if (updated.audioApplied && updated.subtitleApplied) {
        // The carry-over is the effective selection, so the stored preference must not be
        // restored on top of it (NuvioTV prefers the switch preference over the persisted one).
        trackPreferenceRestoreApplied = true
        pendingEngineSwitchTrackPreference = null
    } else {
        pendingEngineSwitchTrackPreference = updated
    }
}

private fun PlayerScreenRuntime.applyCarriedOverSubtitleSelection(
    controller: PlayerEngineController,
    selection: SubtitleCarryOver,
) {
    when (selection) {
        SubtitleCarryOver.Disabled -> {
            controller.selectSubtitleTrack(-1)
            selectedSubtitleIndex = -1
            selectedAddonSubtitleId = null
            useCustomSubtitles = false
            preferredSubtitleSelectionApplied = true
            isUserExplicitSubtitleSelection = true
        }
        is SubtitleCarryOver.External -> {
            val subtitle = selection.subtitle
            selectedAddonSubtitleId = subtitle.selectionKey
            selectedSubtitleIndex = -1
            useCustomSubtitles = true
            preferredSubtitleSelectionApplied = true
            isUserExplicitSubtitleSelection = true
            controller.setSubtitleUri(subtitle.url)
        }
        is SubtitleCarryOver.Embedded -> {
            val track = selection.track
            if (useCustomSubtitles) {
                controller.clearExternalSubtitleAndSelect(track.index)
            } else {
                controller.selectSubtitleTrack(track.index)
            }
            selectedSubtitleIndex = track.index
            selectedAddonSubtitleId = null
            useCustomSubtitles = false
            preferredSubtitleSelectionApplied = true
            isUserExplicitSubtitleSelection = true
        }
        SubtitleCarryOver.Pending, SubtitleCarryOver.Skipped -> Unit
    }
}
