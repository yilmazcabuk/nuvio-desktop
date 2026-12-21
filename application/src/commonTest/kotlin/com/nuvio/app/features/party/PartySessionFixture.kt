package com.nuvio.app.features.party

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.time.TestTimeSource

internal class PartySessionFixture : PartyEnvironment, PartyRemote, PartyConnection, PartyChatSession, PartyLinkRemote {
    val media = PartyMedia("movie", "tt1", "movie")
    val info = PartyInfo("room", "ABC234", "host", media = media)
    var snapshot = PartySnapshot(
        party = info,
        members = listOf(PartyMember("host", "Alice"), PartyMember("guest", "Bob")),
        memberId = "host",
        serverTimeMs = 1000L,
    )
    var enabled = true
    var companionStops = 0
    var refreshes = 0
    var closed = 0
    var leaves = 0
    var requests = 0
    var heartbeatCount = 0
    var chat: PartyChatRoom? = null
    var profile: Int? = 1
    val codes = mutableListOf<String>()
    val linked = mutableListOf<String?>()
    val status = mutableListOf<PartyPresence>()
    val tracks = mutableListOf<PartyPresence>()
    val broadcasts = mutableListOf<PartyPlayback>()
    val streams = mutableListOf<PartyStream?>()
    val persisted = mutableListOf<Pair<PartyMedia?, PartyPlayback?>>()
    val messages = mutableListOf<PartyChatMessage>()
    lateinit var message: (PartySignal) -> Unit
    lateinit var connect: (Boolean) -> Unit
    var presence: PartyPresenceChange? = null

    fun session(scope: CoroutineScope) = ManagePartySession(
        scope, this, this, PartyClock(TestTimeSource()) { 100 }, { _, _ -> this }, this, { companionStops++ },
    )

    fun companion(scope: CoroutineScope, active: ActiveParty? = null) = ManagePartyCompanion(
        scope, this, this, { isSignedIn() }, { active }, { _, _ -> this }, this,
    )

    override val signInChanges = MutableStateFlow(true)
    override val serverSupportsParty = MutableStateFlow(true)
    override val foregroundEvents = MutableSharedFlow<Unit>()
    override fun isSignedIn() = signInChanges.value
    override fun supportsParty() = serverSupportsParty.value
    override fun deviceId() = "device"
    override fun profileIndex() = profile
    override suspend fun identity() = PartyIdentity("device", "Alice", null, null, profile)

    override suspend fun create(identity: PartyIdentity, media: PartyMedia, playback: PartyPlayback?) = snapshot
    override suspend fun join(code: String, identity: PartyIdentity) = snapshot.also { codes += code }
    override suspend fun preview(code: String) = PartyPreview(media).also { codes += code }
    override suspend fun heartbeat(partyId: String, deviceId: String) = snapshot.also { heartbeatCount++ }
    override suspend fun update(partyId: String, deviceId: String, media: PartyMedia?, playback: PartyPlayback?) =
        PartySnapshot(ok = true).also { persisted += media to playback }

    override suspend fun leave(partyId: String, deviceId: String) = snapshot.also { leaves++ }
    override suspend fun end(partyId: String, deviceId: String) = snapshot
    override suspend fun setHostOnly(partyId: String, deviceId: String, hostOnly: Boolean) = snapshot
    override suspend fun removeMember(partyId: String, deviceId: String, memberId: String) = snapshot
    override suspend fun clock() = 1000L
    override suspend fun enabled() = enabled

    override suspend fun linkProfile(deviceId: String, profileIndex: Int, memberId: String?) =
        snapshot.also { linked += memberId }

    override suspend fun open(
        scope: CoroutineScope,
        onMessage: (PartySignal) -> Unit,
        onConnected: (Boolean) -> Unit,
        onPresence: PartyPresenceChange?,
    ) {
        message = onMessage
        connect = onConnected
        presence = onPresence
    }

    override suspend fun track(presence: PartyPresence) { tracks += presence }
    override suspend fun sendStatus(presence: PartyPresence) { status += presence }
    override suspend fun sendPlayback(playback: PartyPlayback) { broadcasts += playback }
    override suspend fun sendStream(memberId: String, stream: PartyStream?) { streams += stream }
    override suspend fun requestState(memberId: String) { requests++ }
    override suspend fun close() { closed++ }

    override fun start(next: PartyChatRoom) { chat = next }
    override fun stop() { chat = null }
    override fun refresh() { refreshes++ }
    override fun receive(message: PartyChatMessage) { messages += message }
}
