package com.nuvio.app.features.party

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ManagePartyCompanion(
    private val scope: CoroutineScope,
    private val remote: PartyLinkRemote,
    private val environment: PartyEnvironment,
    private val canUse: () -> Boolean,
    private val activeParty: () -> ActiveParty?,
    private val openChannel: (String, String) -> PartyConnection,
    private val chat: PartyChatSession,
    private val onFailure: (Throwable, String) -> Unit = { _, _ -> },
) {
    private val dispatcher = scope.coroutineContext.minusKey(Job)
    private val _state = MutableStateFlow(PartyCompanionState())
    val state: StateFlow<PartyCompanionState> = _state.asStateFlow()

    private var profileIndex: Int? = null
    private var channel: PartyConnection? = null
    private var session: Job? = null

    init {
        scope.launch {
            environment.signInChanges.collect { signedIn ->
                if (!signedIn) end(null)
            }
        }
    }

    fun start() {
        scope.launch {
            if (_state.value.active || session?.isActive == true) return@launch
            session = scope.launch { link() }
        }
    }

    fun leave() {
        scope.launch { end(null) }
    }

    suspend fun stop() {
        withContext(dispatcher) { end(null) }
    }

    private suspend fun link() {
        val index = environment.profileIndex() ?: return
        if (!canUse() || activeParty() != null) return
        val snapshot = runRemote { remote.linkProfile(environment.deviceId(), index, null) } ?: return
        if (snapshot.error != null) return
        open(snapshot, index)
    }

    private fun open(snapshot: PartySnapshot, index: Int) {
        val info = snapshot.party ?: return
        val memberId = snapshot.memberId ?: return
        profileIndex = index
        _state.value = PartyCompanionState(
            link = PartyCompanionLink(
                partyId = info.id,
                memberId = memberId,
                members = snapshot.members,
                media = info.media,
            ),
        )
        chat.start(PartyChatRoom(info.id, memberId, snapshot.members))
        val job = SupervisorJob(scope.coroutineContext[Job])
        val sessionScope = CoroutineScope(dispatcher + job)
        val partyChannel = openChannel(info.id, memberId)
        session = job
        channel = partyChannel
        sessionScope.launch {
            runCatching {
                partyChannel.open(
                    scope = sessionScope,
                    onMessage = { event -> sessionScope.launch { onMessage(event) } },
                    onConnected = { connected -> sessionScope.launch { onConnection(connected) } },
                )
            }.onFailure { onFailure(it, "Companion channel failed") }
        }
    }

    private suspend fun onConnection(connected: Boolean) {
        updateLink { it.copy(connected = connected, reconnecting = !connected && (it.connected || it.reconnecting)) }
        if (!connected) return
        val link = _state.value.link ?: return
        val index = profileIndex ?: return
        val snapshot = runRemote { remote.linkProfile(environment.deviceId(), index, link.memberId) } ?: return
        when (snapshot.error) {
            null -> {
                updateLink { it.copy(members = snapshot.members, media = snapshot.party?.media ?: it.media) }
                chat.refresh()
            }
            "party_ended" -> scope.launch { end(PartyCompanionError.Ended) }
            else -> scope.launch { end(PartyCompanionError.SeatLeft) }
        }
    }

    private fun onMessage(event: PartySignal) {
        val link = _state.value.link ?: return
        when (event) {
            is PartySignal.Chat -> chat.receive(event.message)
            is PartySignal.Media -> updateLink { it.copy(media = event.media) }
            is PartySignal.MemberLeft -> if (event.memberId == link.memberId) {
                scope.launch { end(PartyCompanionError.SeatLeft) }
            }
            is PartySignal.Ended -> scope.launch { end(PartyCompanionError.Ended) }
            else -> Unit
        }
    }

    private suspend fun end(error: PartyCompanionError?) {
        session?.cancel()
        session = null
        channel?.close()
        channel = null
        if (_state.value.link != null) chat.stop()
        _state.value = PartyCompanionState(error = error)
    }

    private fun updateLink(transform: (PartyCompanionLink) -> PartyCompanionLink) {
        _state.update { current -> current.link?.let { current.copy(link = transform(it)) } ?: current }
    }

    private suspend fun <T> runRemote(block: suspend () -> T): T? =
        try {
            block()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            onFailure(error, "Companion call failed")
            null
        }
}
