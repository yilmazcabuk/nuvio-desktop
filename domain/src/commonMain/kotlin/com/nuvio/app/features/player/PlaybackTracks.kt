package com.nuvio.app.features.player

data class AudioTrack(
    val index: Int,
    val id: String,
    val label: String,
    val language: String? = null,
    val isSelected: Boolean = false,
)

data class SubtitleTrack(
    val index: Int,
    val id: String,
    val label: String,
    val language: String? = null,
    val isSelected: Boolean = false,
    val isForced: Boolean = false,
    val formatBadge: SubtitleFormatBadge? = null,
)

enum class SubtitleFormatBadge(val label: String) {
    ASS("ASS"),
    PGS("PGS"),
    VOBSUB("VobSub"),
    DVB("DVB"),
}

data class AddonSubtitle(
    val id: String,
    val url: String,
    val language: String,
    val display: String,
    val addonName: String? = null,
    val isSelected: Boolean = false,
    val label: String? = null,
    val title: String? = null,
)

const val SUBTITLE_DELAY_MIN_MS = -60_000
const val SUBTITLE_DELAY_MAX_MS = 60_000
const val SUBTITLE_AUTO_SYNC_REACTION_COMPENSATION_MS = 300L
const val AUDIO_DELAY_MIN_MS = -60_000
const val AUDIO_DELAY_MAX_MS = 60_000

data class PersistedPlayerTrackPreference(
    val subtitleType: String? = null,
    val subtitleLanguage: String? = null,
    val subtitleName: String? = null,
    val subtitleTrackId: String? = null,
    val addonSubtitleId: String? = null,
    val addonSubtitleUrl: String? = null,
    val addonSubtitleItemId: String? = null,
    val addonSubtitleAddonName: String? = null,
    val audioLanguage: String? = null,
    val audioName: String? = null,
    val audioTrackId: String? = null,
    val subtitleIsForced: Boolean? = null,
    val secondarySubtitleType: String? = null,
    val secondarySubtitleLanguage: String? = null,
    val secondarySubtitleName: String? = null,
    val secondarySubtitleTrackId: String? = null,
    val secondaryAddonSubtitleId: String? = null,
    val secondaryAddonSubtitleUrl: String? = null,
    val secondaryAddonSubtitleItemId: String? = null,
    val secondaryAddonSubtitleAddonName: String? = null,
    val secondarySubtitleIsForced: Boolean? = null,
)

object PersistedSubtitleSelectionType {
    const val INTERNAL = "INTERNAL"
    const val ADDON = "ADDON"
    const val DISABLED = "DISABLED"
}

fun subtitlePreferenceItemKey(videoId: String, season: Int?, episode: Int?): String =
    "$videoId|${season ?: -1}|${episode ?: -1}"

fun persistedAddonSubtitleUrlForItem(
    preference: PersistedPlayerTrackPreference,
    itemId: String,
): String? {
    if (preference.subtitleType != PersistedSubtitleSelectionType.ADDON) return null
    val currentItemId = itemId.trim().takeIf { it.isNotBlank() } ?: return null
    val storedItemId = preference.addonSubtitleItemId?.trim()?.takeIf { it.isNotBlank() } ?: return null
    if (storedItemId != currentItemId) return null
    return preference.addonSubtitleUrl?.trim()?.takeIf { it.isNotBlank() }
}

fun PersistedPlayerTrackPreference.withAudio(track: AudioTrack?) = copy(
    audioLanguage = track?.language,
    audioName = track?.label,
    audioTrackId = track?.id,
)

fun PersistedPlayerTrackPreference.withInternalSubtitle(track: SubtitleTrack?) = copy(
    subtitleType = if (track == null) PersistedSubtitleSelectionType.DISABLED else PersistedSubtitleSelectionType.INTERNAL,
    subtitleLanguage = track?.language,
    subtitleName = track?.label,
    subtitleTrackId = track?.id,
    subtitleIsForced = track?.isForced,
    addonSubtitleId = null,
    addonSubtitleUrl = null,
    addonSubtitleItemId = null,
    addonSubtitleAddonName = null,
)

fun PersistedPlayerTrackPreference.withAddonSubtitle(subtitle: AddonSubtitle, itemId: String?) = copy(
    subtitleType = PersistedSubtitleSelectionType.ADDON,
    subtitleLanguage = subtitle.language,
    subtitleName = subtitle.display,
    subtitleTrackId = null,
    addonSubtitleId = subtitle.id,
    addonSubtitleUrl = subtitle.url,
    addonSubtitleItemId = itemId,
    addonSubtitleAddonName = subtitle.addonName,
    subtitleIsForced = null,
)

fun PersistedPlayerTrackPreference.withSecondaryInternalSubtitle(track: SubtitleTrack?) = copy(
    secondarySubtitleType = if (track == null) PersistedSubtitleSelectionType.DISABLED else PersistedSubtitleSelectionType.INTERNAL,
    secondarySubtitleLanguage = track?.language,
    secondarySubtitleName = track?.label,
    secondarySubtitleTrackId = track?.id,
    secondarySubtitleIsForced = track?.isForced,
    secondaryAddonSubtitleId = null,
    secondaryAddonSubtitleUrl = null,
    secondaryAddonSubtitleItemId = null,
    secondaryAddonSubtitleAddonName = null,
)

fun PersistedPlayerTrackPreference.withSecondaryAddonSubtitle(subtitle: AddonSubtitle, itemId: String?) = copy(
    secondarySubtitleType = PersistedSubtitleSelectionType.ADDON,
    secondarySubtitleLanguage = subtitle.language,
    secondarySubtitleName = subtitle.display,
    secondarySubtitleTrackId = null,
    secondaryAddonSubtitleId = subtitle.id,
    secondaryAddonSubtitleUrl = subtitle.url,
    secondaryAddonSubtitleItemId = itemId,
    secondaryAddonSubtitleAddonName = subtitle.addonName,
    secondarySubtitleIsForced = null,
)

fun PersistedPlayerTrackPreference.asSecondarySubtitlePreference(): PersistedPlayerTrackPreference =
    PersistedPlayerTrackPreference(
        subtitleType = secondarySubtitleType,
        subtitleLanguage = secondarySubtitleLanguage,
        subtitleName = secondarySubtitleName,
        subtitleTrackId = secondarySubtitleTrackId,
        addonSubtitleId = secondaryAddonSubtitleId,
        addonSubtitleUrl = secondaryAddonSubtitleUrl,
        addonSubtitleItemId = secondaryAddonSubtitleItemId,
        addonSubtitleAddonName = secondaryAddonSubtitleAddonName,
        subtitleIsForced = secondarySubtitleIsForced,
    )

fun subtitleDelayForCue(capturedMs: Long, startMs: Long): Int =
    (capturedMs - startMs - SUBTITLE_AUTO_SYNC_REACTION_COMPENSATION_MS)
        .coerceIn(SUBTITLE_DELAY_MIN_MS.toLong(), SUBTITLE_DELAY_MAX_MS.toLong())
        .toInt()
