package com.nuvio.app.features.party

import co.touchlab.kermit.Logger
import com.nuvio.app.core.sync.SyncClientIdentity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.json.JsonObject
import kotlin.random.Random

private object PartyChatApi : PartyChatRemote {
    override suspend fun history(partyId: String, after: Long?): List<PartyChatMessage>? =
        PartyApi.listMessages(partyId, SyncClientIdentity.currentClientId(), after)
            .takeIf { it.error == null }
            ?.messages
            ?.map { it.toMessage() }

    override suspend fun send(partyId: String, body: String, clientId: String): PartyChatMessage? =
        PartyApi.sendMessage(partyId, SyncClientIdentity.currentClientId(), body, clientId).message?.toMessage()
}

object PartyChat {
    const val MAX_LENGTH = PARTY_CHAT_MAX_LENGTH
    private const val CLIENT_ID_LENGTH = 20
    private const val CLIENT_ID_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"

    private val log = Logger.withTag("PartyChat")
    val draft = MutableStateFlow("")
    internal val session = ManagePartyChat(
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default.limitedParallelism(1)),
        remote = PartyChatApi,
        nowMs = { PartyRepository.nowMs() },
        newClientId = { buildString { repeat(CLIENT_ID_LENGTH) { append(CLIENT_ID_ALPHABET.random(Random.Default)) } } },
        clearDraft = { draft.value = "" },
        onFailure = { error, message -> log.w(error) { message } },
    )

    val messages = session.messages
    val unread = session.unread

    fun setOpen(value: Boolean) = session.setOpen(value)
    fun send(text: String) = session.send(text)
    fun retry(key: String) = session.retry(key)
    internal fun start(next: PartyChatRoom) = session.start(next)
    internal fun stop() = session.stop()
    internal fun refresh() = session.refresh()

    internal fun receive(payload: JsonObject) {
        val message = runCatching { partyJson.decodeFromJsonElement(PartyChatPayload.serializer(), payload) }.getOrNull()
        message?.let { session.receive(it.toMessage()) }
    }
}
