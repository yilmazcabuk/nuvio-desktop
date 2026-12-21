package com.nuvio.app.features.party

enum class PartyCompanionError {
    SeatLeft,
    Ended,
}

data class PartyCompanionLink(
    val partyId: String,
    val memberId: String,
    val members: List<PartyMember>,
    val media: PartyMedia,
    val connected: Boolean = false,
    val reconnecting: Boolean = false,
) {
    val seat: PartyMember?
        get() = members.firstOrNull { it.id == memberId }
}

data class PartyCompanionState(
    val link: PartyCompanionLink? = null,
    val error: PartyCompanionError? = null,
) {
    val active: Boolean
        get() = link != null || error != null
}
