@file:kotlinx.serialization.UseSerializers(com.nuvio.app.features.streams.StreamBadgeSerializer::class)

package com.nuvio.app.features.party

import com.nuvio.app.features.streams.StreamBadge
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val partyJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

@Serializable
internal data class PartyIdentityPayload(
    @SerialName("device_id") val deviceId: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String?,
    @SerialName("avatar_color") val avatarColor: String?,
    @SerialName("profile_index") val profileIndex: Int?,
)

internal fun PartyIdentity.toPayload() = PartyIdentityPayload(deviceId, displayName, avatarUrl, avatarColor, profileIndex)

@Serializable
internal data class PartySourcePayload(
    @SerialName("info_hash") val infoHash: String? = null,
    @SerialName("file_idx") val fileIdx: Int? = null,
    val filename: String? = null,
    @SerialName("video_size") val videoSize: Long? = null,
    @SerialName("binge_group") val bingeGroup: String? = null,
    @SerialName("addon_id") val addonId: String? = null,
    val name: String? = null,
) {
    fun toSource() = PartySource(infoHash, fileIdx, filename, videoSize, bingeGroup, addonId, name)
}

internal fun PartySource.toPayload() = PartySourcePayload(infoHash, fileIdx, filename, videoSize, bingeGroup, addonId, name)

@Serializable
internal data class PartyMediaPayload(
    val type: String,
    @SerialName("meta_id") val metaId: String,
    @SerialName("meta_type") val metaType: String,
    @SerialName("video_id") val videoId: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val title: String = "",
    @SerialName("episode_title") val episodeTitle: String? = null,
    val description: String? = null,
    val poster: String? = null,
    val background: String? = null,
    val logo: String? = null,
    val source: PartySourcePayload? = null,
) {
    fun toMedia() = PartyMedia(
        type, metaId, metaType, videoId, season, episode, title, episodeTitle, description, poster,
        background, logo, source?.toSource(),
    )
}

internal fun PartyMedia.toPayload() = PartyMediaPayload(
    type, metaId, metaType, videoId, season, episode, title, episodeTitle, description, poster,
    background, logo, source?.toPayload(),
)

@Serializable
internal data class PartyStreamPayload(
    @SerialName("media_key") val mediaKey: String,
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    @SerialName("response_headers") val responseHeaders: Map<String, String> = emptyMap(),
    val name: String? = null,
    val description: String? = null,
    @SerialName("addon_name") val addonName: String = "",
    @SerialName("addon_id") val addonId: String = "",
    @SerialName("addon_logo") val addonLogo: String? = null,
    val filename: String? = null,
    @SerialName("video_size") val videoSize: Long? = null,
    @SerialName("binge_group") val bingeGroup: String? = null,
    @SerialName("stream_type") val streamType: String? = null,
    val badges: List<StreamBadge> = emptyList(),
    // Guests need the host's ClearKey pairs to play the same stream.
    @SerialName("clear_keys") val clearKeys: String? = null,
) {
    fun toStream() = PartyStream(
        mediaKey, url, headers, responseHeaders, name, description, addonName, addonId, addonLogo,
        filename, videoSize, bingeGroup, streamType, badges, clearKeys,
    )
}

internal fun PartyStream.toPayload() = PartyStreamPayload(
    mediaKey, url, headers, responseHeaders, name, description, addonName, addonId, addonLogo,
    filename, videoSize, bingeGroup, streamType, badges, clearKeys,
)

@Serializable
internal data class PartyPlaybackPayload(
    val seq: Long,
    @SerialName("member_id") val memberId: String? = null,
    val paused: Boolean,
    @SerialName("position_ms") val positionMs: Long,
    val rate: Float = 1f,
    val at: Long,
    @SerialName("media_key") val mediaKey: String? = null,
    val waiting: Boolean = false,
) {
    fun toPlayback() = PartyPlayback(seq, memberId, paused, positionMs, rate, at, mediaKey, waiting)
}

internal fun PartyPlayback.toPayload() =
    PartyPlaybackPayload(seq, memberId, paused, positionMs, rate, at, mediaKey, waiting)

@Serializable
internal data class PartyMemberPayload(
    val id: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("avatar_color") val avatarColor: String? = null,
) {
    fun toMember() = PartyMember(id, displayName, avatarUrl, avatarColor)
}

@Serializable
internal data class PartyPreviewPayload(
    val media: PartyMediaPayload? = null,
    val host: PartyMemberPayload? = null,
    val members: Int = 0,
    @SerialName("max_members") val maxMembers: Int = 0,
    val error: String? = null,
) {
    fun toPreview() = PartyPreview(media?.toMedia(), host?.toMember(), members, maxMembers, error)
}

@Serializable
internal enum class PartyStatusPayload {
    @SerialName("browsing") Browsing,
    @SerialName("loading") Loading,
    @SerialName("buffering") Buffering,
    @SerialName("ready") Ready,
    @SerialName("behind") Behind,
}

@Serializable
internal data class PartyPresencePayload(
    @SerialName("member_id") val memberId: String,
    val status: PartyStatusPayload = PartyStatusPayload.Browsing,
    @SerialName("media_key") val mediaKey: String? = null,
    @SerialName("behind_ms") val behindMs: Long? = null,
) {
    fun toPresence() = PartyPresence(memberId, PartyMemberStatus.valueOf(status.name), mediaKey, behindMs)
}

internal fun PartyPresence.toPayload() =
    PartyPresencePayload(memberId, PartyStatusPayload.valueOf(status.name), mediaKey, behindMs)

@Serializable
internal data class PartyInfoPayload(
    val id: String,
    val code: String,
    @SerialName("host_member_id") val hostMemberId: String? = null,
    @SerialName("host_only") val hostOnly: Boolean = false,
    val media: PartyMediaPayload,
    @SerialName("playback") private val playbackPayload: PartyPlaybackPayload? = null,
    @SerialName("max_members") val maxMembers: Int = 3,
) {
    fun toInfo() = PartyInfo(id, code, hostMemberId, hostOnly, media.toMedia(), playbackPayload?.toPlayback(), maxMembers)
}

@Serializable
internal data class PartySnapshotPayload(
    val party: PartyInfoPayload? = null,
    val members: List<PartyMemberPayload> = emptyList(),
    @SerialName("member_id") val memberId: String? = null,
    @SerialName("server_time_ms") val serverTimeMs: Long? = null,
    val error: String? = null,
    val ok: Boolean? = null,
) {
    fun toSnapshot() = PartySnapshot(party?.toInfo(), members.map { it.toMember() }, memberId, serverTimeMs, error, ok)
}

@Serializable
internal data class PartyChatPayload(
    val id: Long,
    @SerialName("member_id") val memberId: String,
    val name: String = "",
    @SerialName("avatar_url") val avatarUrl: String? = null,
    @SerialName("avatar_color") val avatarColor: String? = null,
    val body: String,
    @SerialName("client_id") val clientId: String? = null,
    @SerialName("sent_at") val sentAt: Long = 0L,
    val mine: Boolean = false,
)

@Serializable
internal data class PartyChatSendResult(
    val message: PartyChatPayload? = null,
    val error: String? = null,
)

@Serializable
internal data class PartyChatHistory(
    val messages: List<PartyChatPayload> = emptyList(),
    val error: String? = null,
)

internal fun PartyChatPayload.toMessage() = PartyChatMessage(
    key = "id:$id",
    id = id,
    memberId = memberId,
    name = name,
    avatarUrl = avatarUrl,
    avatarColor = avatarColor,
    body = body,
    sentAt = sentAt,
    mine = mine,
    clientId = clientId,
)
