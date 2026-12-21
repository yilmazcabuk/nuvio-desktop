package com.nuvio.app.features.party

import com.nuvio.app.features.streams.StreamBadge
import com.nuvio.app.features.streams.StreamBehaviorHints
import com.nuvio.app.features.streams.StreamItem
import com.nuvio.app.features.streams.StreamProxyHeaders
import com.nuvio.app.features.streams.normalizedStreamClearKeys

data class PartySource(
    val infoHash: String? = null,
    val fileIdx: Int? = null,
    val filename: String? = null,
    val videoSize: Long? = null,
    val bingeGroup: String? = null,
    val addonId: String? = null,
    val name: String? = null,
)

data class PartyMedia(
    val type: String,
    val metaId: String,
    val metaType: String,
    val videoId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val title: String = "",
    val episodeTitle: String? = null,
    val description: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val source: PartySource? = null,
) {
    val key: String
        get() = partyMediaKey(metaType, metaId, season, episode)
}

data class PartyStream(
    val mediaKey: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val responseHeaders: Map<String, String> = emptyMap(),
    val name: String? = null,
    val description: String? = null,
    val addonName: String = "",
    val addonId: String = "",
    val addonLogo: String? = null,
    val filename: String? = null,
    val videoSize: Long? = null,
    val bingeGroup: String? = null,
    val streamType: String? = null,
    val badges: List<StreamBadge> = emptyList(),
    // Guests need the host's ClearKey pairs to play the same stream.
    val clearKeys: String? = null,
) {
    fun toStreamItem(): StreamItem = StreamItem(
        name = name,
        description = description,
        url = url,
        addonName = addonName,
        addonId = addonId,
        addonLogo = addonLogo,
        streamType = streamType,
        behaviorHints = StreamBehaviorHints(
            bingeGroup = bingeGroup,
            videoSize = videoSize,
            filename = filename,
            proxyHeaders = StreamProxyHeaders(request = headers, response = responseHeaders),
            clearKeys = clearKeys.normalizedStreamClearKeys(),
        ),
        badges = badges,
    )
}

fun isShareableStreamUrl(url: String): Boolean = SHAREABLE_URL.containsMatchIn(url)

private val SHAREABLE_URL = Regex("^https?://(?!localhost|127\\.|0\\.0\\.0\\.0|\\[::1])[^\\s/]+", RegexOption.IGNORE_CASE)

data class PartyMember(
    override val id: String,
    val displayName: String,
    val avatarUrl: String? = null,
    val avatarColor: String? = null,
) : PartyParticipant

data class PartyPreview(
    val media: PartyMedia? = null,
    val host: PartyMember? = null,
    val members: Int = 0,
    val maxMembers: Int = 0,
    val error: String? = null,
) {
    val isFull: Boolean
        get() = maxMembers in 1..members
}

enum class PartyMemberStatus {
    Browsing,
    Loading,
    Buffering,
    Ready,
    Behind,
}

data class PartyPresence(
    override val memberId: String,
    val status: PartyMemberStatus = PartyMemberStatus.Browsing,
    override val mediaKey: String? = null,
    val behindMs: Long? = null,
) : MemberPresence {
    override val isWaiting: Boolean
        get() = status == PartyMemberStatus.Loading || status == PartyMemberStatus.Buffering
}

enum class PartyError {
    NotFound,
    Full,
    Removed,
    Ended,
    RateLimited,
    SignInRequired,
    Unavailable,
    Network,
}

fun partyErrorOf(code: String?): PartyError? = when (code) {
    null -> null
    "party_not_found" -> PartyError.NotFound
    "party_full" -> PartyError.Full
    "removed", "not_member" -> PartyError.Removed
    "party_ended" -> PartyError.Ended
    "rate_limited" -> PartyError.RateLimited
    "unavailable" -> PartyError.Unavailable
    else -> PartyError.Network
}

data class ActiveParty(
    val id: String,
    val code: String,
    override val memberId: String,
    override val hostMemberId: String?,
    override val members: List<PartyMember>,
    override val presence: Map<String, PartyPresence>,
    val media: PartyMedia,
    val maxMembers: Int,
    override val connected: Boolean,
    override val hostOnly: Boolean = false,
    val sharing: Boolean = false,
) : PartyRoom {
    override val mediaKey: String get() = media.key

    fun member(id: String?): PartyMember? = members.firstOrNull { it.id == id }
}

sealed interface PartyEvent {
    data class MemberJoined(val name: String) : PartyEvent
    data class MemberLeft(val name: String) : PartyEvent
    data object Removed : PartyEvent
    data object Ended : PartyEvent
    data class MediaChanged(val media: PartyMedia) : PartyEvent
    data class ControlChanged(val hostOnly: Boolean) : PartyEvent
}

data class PartyNotice(
    val name: String,
    val action: PartyAction,
    val positionMs: Long,
    val rate: Float,
)
