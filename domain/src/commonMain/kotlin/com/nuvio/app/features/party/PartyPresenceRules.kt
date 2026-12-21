package com.nuvio.app.features.party

enum class PartyPresenceState {
    Watching,
    Busy,
    Away,
    Offline,
}

fun ActiveParty.presenceOf(member: PartyMember): PartyPresence? =
    presence[member.id] ?: PartyPresence(memberId = member.id).takeIf { member.id == memberId }

fun ActiveParty.presenceState(member: PartyMember): PartyPresenceState {
    val presence = presenceOf(member) ?: return PartyPresenceState.Offline
    if (presence.mediaKey != media.key) return PartyPresenceState.Away
    return when (presence.status) {
        PartyMemberStatus.Ready -> PartyPresenceState.Watching
        PartyMemberStatus.Loading, PartyMemberStatus.Buffering -> PartyPresenceState.Busy
        PartyMemberStatus.Browsing, PartyMemberStatus.Behind -> PartyPresenceState.Away
    }
}

fun ActiveParty.behindMs(member: PartyMember): Long? =
    presenceOf(member)
        ?.takeIf { it.status == PartyMemberStatus.Behind && it.mediaKey == media.key }
        ?.let { it.behindMs ?: 0L }
