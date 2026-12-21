package com.nuvio.app.features.party

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import com.nuvio.app.features.player.skip.NextEpisodeInfo
import com.nuvio.app.features.streams.StreamItem

const val PARTY_DESCRIPTION_LIMIT = 600

fun StreamItem.toPartyStream(
    mediaKey: String,
    url: String,
    audioUrl: String?,
    headers: Map<String, String>,
    responseHeaders: Map<String, String>,
    filename: String?,
    streamType: String?,
): PartyStream? {
    if (!isShareableStreamUrl(url) || audioUrl != null) return null
    // A media server stream that signs in through its headers would hand the server token to every member.
    if (serverTarget != null && headers.isNotEmpty()) return null
    return PartyStream(
        mediaKey = mediaKey,
        url = url,
        headers = headers,
        responseHeaders = responseHeaders,
        name = name,
        description = description,
        addonName = addonName,
        addonId = addonId,
        addonLogo = addonLogo,
        filename = filename ?: behaviorHints.filename,
        videoSize = behaviorHints.videoSize,
        bingeGroup = behaviorHints.bingeGroup,
        streamType = streamType,
        badges = badges,
        clearKeys = behaviorHints.clearKeys,
    )
}

sealed interface PartyMediaChange {
    data object Unchanged : PartyMediaChange
    data object PlayNext : PartyMediaChange
    data class SelectEpisode(val video: MetaVideo) : PartyMediaChange
    data object DifferentTitle : PartyMediaChange
}

fun PartyMedia.changeFrom(
    currentKey: String,
    currentMetaId: String,
    isSeries: Boolean,
    next: NextEpisodeInfo?,
    episodes: List<MetaVideo>,
): PartyMediaChange {
    if (key == currentKey) return PartyMediaChange.Unchanged
    if (metaId == currentMetaId && isSeries && season != null && episode != null) {
        if (next != null && next.hasAired && next.season == season && next.episode == episode) {
            return PartyMediaChange.PlayNext
        }
        val video = episodes.firstOrNull { it.season == season && it.episode == episode }
        if (video != null) return PartyMediaChange.SelectEpisode(video)
    }
    return PartyMediaChange.DifferentTitle
}

fun PlayerPlaybackSnapshot.projectedPositionMs(elapsedMs: Long?): Long {
    if (!isPlaying || isLoading) return positionMs
    return positionMs + ((elapsedMs ?: 0L).coerceIn(0L, 1_000L) * playbackSpeed).toLong()
}

fun ActiveParty.shouldPauseOnExit(playerKey: String, playback: PartyPlayback): Boolean =
    mediaKey == playerKey && !playback.paused && presence.values.none {
        it.memberId != memberId && it.mediaKey == mediaKey && it.status != PartyMemberStatus.Browsing
    }
