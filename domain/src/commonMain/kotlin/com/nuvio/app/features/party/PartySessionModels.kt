package com.nuvio.app.features.party

data class PartyIdentity(
    val deviceId: String,
    val displayName: String,
    val avatarUrl: String?,
    val avatarColor: String?,
    val profileIndex: Int?,
)

data class PartyInfo(
    val id: String,
    val code: String,
    val hostMemberId: String? = null,
    val hostOnly: Boolean = false,
    val media: PartyMedia,
    val playback: PartyPlayback? = null,
    val maxMembers: Int = 3,
)

data class PartySnapshot(
    val party: PartyInfo? = null,
    val members: List<PartyMember> = emptyList(),
    val memberId: String? = null,
    val serverTimeMs: Long? = null,
    val error: String? = null,
    val ok: Boolean? = null,
)

fun PartySnapshot.toActiveParty(): ActiveParty? {
    val info = party ?: return null
    val self = memberId ?: return null
    return ActiveParty(
        id = info.id,
        code = info.code,
        memberId = self,
        hostMemberId = info.hostMemberId,
        members = members,
        presence = emptyMap(),
        media = info.media,
        maxMembers = info.maxMembers,
        connected = false,
        hostOnly = info.hostOnly,
    )
}
