package com.nuvio.app.features.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow

interface PartyRemote {
    suspend fun create(identity: PartyIdentity, media: PartyMedia, playback: PartyPlayback?): PartySnapshot
    suspend fun join(code: String, identity: PartyIdentity): PartySnapshot
    suspend fun preview(code: String): PartyPreview
    suspend fun heartbeat(partyId: String, deviceId: String): PartySnapshot
    suspend fun update(partyId: String, deviceId: String, media: PartyMedia?, playback: PartyPlayback?): PartySnapshot
    suspend fun leave(partyId: String, deviceId: String): PartySnapshot
    suspend fun end(partyId: String, deviceId: String): PartySnapshot
    suspend fun setHostOnly(partyId: String, deviceId: String, hostOnly: Boolean): PartySnapshot
    suspend fun removeMember(partyId: String, deviceId: String, memberId: String): PartySnapshot
    suspend fun clock(): Long
    suspend fun enabled(): Boolean
}

fun interface PartyLinkRemote {
    suspend fun linkProfile(deviceId: String, profileIndex: Int, memberId: String?): PartySnapshot
}

interface PartyEnvironment {
    val signInChanges: Flow<Boolean>
    val serverSupportsParty: Flow<Boolean>
    val foregroundEvents: Flow<Unit>
    fun isSignedIn(): Boolean
    fun supportsParty(): Boolean
    fun deviceId(): String
    fun profileIndex(): Int?
    suspend fun identity(): PartyIdentity
}

sealed interface PartySignal {
    data class State(val playback: PartyPlayback) : PartySignal
    data class StateRequest(val memberId: String?) : PartySignal
    data class Status(val presence: PartyPresence) : PartySignal
    data class Control(val hostOnly: Boolean) : PartySignal
    data class MemberJoined(val memberId: String?) : PartySignal
    data class MemberLeft(val memberId: String?, val removed: Boolean, val hostMemberId: String?) : PartySignal
    data class Ended(val disabled: Boolean) : PartySignal
    data class Media(val media: PartyMedia, val playback: PartyPlayback?) : PartySignal
    data class Stream(val memberId: String?, val stream: PartyStream?) : PartySignal
    data class Chat(val message: PartyChatMessage) : PartySignal
}

typealias PartyPresenceChange = (joins: Map<String, PartyPresence?>, leaves: Set<String>) -> Unit

interface PartyConnection {
    suspend fun open(
        scope: CoroutineScope,
        onMessage: (PartySignal) -> Unit,
        onConnected: (Boolean) -> Unit,
        onPresence: PartyPresenceChange? = null,
    )

    suspend fun track(presence: PartyPresence)
    suspend fun sendStatus(presence: PartyPresence)
    suspend fun sendPlayback(playback: PartyPlayback)
    suspend fun sendStream(memberId: String, stream: PartyStream?)
    suspend fun requestState(memberId: String)
    suspend fun close()
}
