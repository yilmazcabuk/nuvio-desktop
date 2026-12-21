package com.nuvio.app.features.party

import co.touchlab.kermit.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

object PartyCompanion {
    private val log = Logger.withTag("PartyCompanion")
    private val companion: ManagePartyCompanion = ManagePartyCompanion(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
        remote = PartyApi,
        environment = AppPartyEnvironment,
        canUse = { PartyRepository.canUse },
        activeParty = { PartyRepository.state.value.party },
        openChannel = { id, member ->
            PartyConnectionAdapter(PartyChannel(id, member, PartyChannel.COMPANION_EVENTS))
        },
        chat = PartyChat.session,
        onFailure = { error, message -> log.w(error) { message } },
    )

    val state = companion.state
    fun start() = companion.start()
    fun leave() = companion.leave()
    internal suspend fun stop(): Unit = companion.stop()
}
