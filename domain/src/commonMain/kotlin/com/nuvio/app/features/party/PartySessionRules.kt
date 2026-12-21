package com.nuvio.app.features.party

private val avatarColorPattern = Regex("^#[0-9A-Fa-f]{6}$")

fun partyIdentity(
    deviceId: String,
    profileName: String?,
    avatarUrl: String?,
    avatarColor: String?,
    profileIndex: Int?,
    trustedStorageRoot: String?,
) = PartyIdentity(
    deviceId = deviceId,
    displayName = profileName?.trim()?.takeIf { it.isNotEmpty() }?.take(40) ?: "Nuvio",
    avatarUrl = avatarUrl?.takeIf {
        it.length <= 512 && (it.startsWith("https://") || trustedStorageRoot != null && it.startsWith(trustedStorageRoot))
    },
    avatarColor = avatarColor?.takeIf(avatarColorPattern::matches),
    profileIndex = profileIndex,
)

fun partyInviteLink(code: String, customServer: Boolean): String =
    if (customServer) "nuvio://party/$code" else "https://nuvio.tv/party/$code"

fun ActiveParty.acceptsPlayback(candidate: PartyPlayback, current: PartyPlayback?): Boolean =
    (candidate.mediaKey == null || candidate.mediaKey == mediaKey) &&
        (!hostOnly || candidate.memberId == hostMemberId) &&
        PartySync.isNewer(candidate, current)

fun ActiveParty.nextPlayback(
    current: PartyPlayback?,
    paused: Boolean,
    positionMs: Long,
    rate: Float,
    waiting: Boolean,
    mediaKey: String,
    at: Long,
) = PartyPlayback(
    seq = (current?.seq ?: 0L) + 1L,
    memberId = memberId,
    paused = paused,
    positionMs = positionMs.coerceAtLeast(0L),
    rate = rate.coerceIn(0.25f, 4f),
    at = at,
    mediaKey = mediaKey,
    waiting = waiting,
)

fun ActiveParty.withMembers(info: PartyInfo, members: List<PartyMember>): ActiveParty = copy(
    members = members,
    hostMemberId = info.hostMemberId,
    maxMembers = info.maxMembers,
    hostOnly = info.hostOnly,
    presence = presence.filterKeys { key -> members.any { it.id == key } },
)

data class PartyPresenceUpdate(
    val presence: Map<String, PartyPresence>,
    val ready: Set<String>,
    val membersLeft: Boolean,
)

fun ActiveParty.updatePresence(joins: Map<String, PartyPresence?>, leaves: Set<String>): PartyPresenceUpdate {
    val updated = presence.toMutableMap()
    val left = leaves.filter { it != memberId && it !in joins }
    updated -= left.toSet()
    val ready = mutableSetOf<String>()
    joins.forEach { (key, value) ->
        if (key == memberId || key in updated) return@forEach
        updated[key] = value?.copy(memberId = key) ?: PartyPresence(memberId = key)
        if (value?.status == PartyMemberStatus.Ready) ready += key
    }
    return PartyPresenceUpdate(updated, ready, left.isNotEmpty())
}
