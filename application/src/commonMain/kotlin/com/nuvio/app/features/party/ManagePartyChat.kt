package com.nuvio.app.features.party

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface PartyChatRemote {
    suspend fun history(partyId: String, after: Long?): List<PartyChatMessage>?
    suspend fun send(partyId: String, body: String, clientId: String): PartyChatMessage?
}

interface PartyChatSession {
    fun start(next: PartyChatRoom)
    fun stop()
    fun refresh()
    fun receive(message: PartyChatMessage)
}

/** Supply a serial scope so room changes, acknowledgments and history updates are ordered. */
class ManagePartyChat(
    private val scope: CoroutineScope,
    private val remote: PartyChatRemote,
    private val nowMs: () -> Long,
    private val newClientId: () -> String,
    private val clearDraft: () -> Unit = {},
    private val onFailure: (Throwable, String) -> Unit = { _, _ -> },
) : PartyChatSession {
    private val syncLock = Mutex()

    private val _messages = MutableStateFlow<List<PartyChatMessage>>(emptyList())
    val messages: StateFlow<List<PartyChatMessage>> = _messages.asStateFlow()

    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread.asStateFlow()

    private var room: PartyChatRoom? = null
    private val ownMemberIds = mutableSetOf<String>()
    private var loaded = false
    private var open = false

    fun setOpen(value: Boolean) {
        scope.launch {
            open = value
            if (value) _unread.value = 0
        }
    }

    fun send(text: String) {
        val body = normalizePartyMessage(text)
        if (body.isEmpty()) return
        scope.launch {
            val current = room ?: return@launch
            val message = current.outgoingMessage(body, newClientId(), nowMs())
            _messages.update { it + message }
            deliver(current.partyId, message)
        }
    }

    fun retry(key: String) {
        scope.launch {
            val target = room?.partyId ?: return@launch
            val message = _messages.value.firstOrNull { it.key == key && it.status == PartyChatStatus.Failed } ?: return@launch
            setStatus(key, PartyChatStatus.Sending)
            deliver(target, message)
        }
    }

    override fun start(next: PartyChatRoom) {
        scope.launch {
            if (room?.partyId != next.partyId) reset()
            room = next
            ownMemberIds += next.memberId
            sync()
        }
    }

    override fun stop() {
        scope.launch { reset() }
    }

    override fun refresh() {
        scope.launch {
            sync()
            val target = room?.partyId ?: return@launch
            _messages.value.filter { it.status == PartyChatStatus.Failed }.forEach { message ->
                setStatus(message.key, PartyChatStatus.Sending)
                deliver(target, message)
            }
        }
    }

    override fun receive(message: PartyChatMessage) {
        scope.launch {
            if (room == null) return@launch
            apply(listOf(message), replaceOlder = false, notify = true)
        }
    }

    private suspend fun sync() {
        syncLock.withLock {
            val target = room?.partyId ?: return
            val after = if (loaded) _messages.value.lastOrNull { it.id != null }?.id else null
            val history = try {
                remote.history(target, after)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Throwable) {
                onFailure(error, "Chat history failed")
                return
            }
            if (target != room?.partyId || history == null) return
            val firstLoad = !loaded
            loaded = true
            apply(
                messages = history,
                replaceOlder = after != null && history.size >= HISTORY_LIMIT,
                notify = !firstLoad,
            )
        }
    }

    private suspend fun deliver(target: String, message: PartyChatMessage) {
        val sent = try {
            remote.send(target, message.body, message.key)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            onFailure(error, "Chat message failed")
            null
        }
        if (target != room?.partyId) return
        if (sent == null) {
            setStatus(message.key, PartyChatStatus.Failed)
            return
        }
        apply(listOf(sent), replaceOlder = false, notify = false)
    }

    private fun apply(messages: List<PartyChatMessage>, replaceOlder: Boolean, notify: Boolean) {
        val result = mergePartyChat(
            current = _messages.value,
            incoming = messages.map { it.recognizeOwnMessage(ownMemberIds) },
            replaceOlder = replaceOlder,
            limit = MESSAGE_LIMIT,
        )
        _messages.value = result.messages
        if (!notify || open) return
        val fromOthers = result.added.filterNot { it.mine }
        if (fromOthers.isEmpty()) return
        _unread.update { it + fromOthers.size }
    }

    private fun setStatus(key: String, status: PartyChatStatus) {
        _messages.update { list -> list.map { if (it.key == key && it.id == null) it.copy(status = status) else it } }
    }

    private fun reset() {
        room = null
        ownMemberIds.clear()
        loaded = false
        clearDraft()
        _messages.value = emptyList()
        _unread.value = 0
    }

    private companion object {
        const val HISTORY_LIMIT = 100
        const val MESSAGE_LIMIT = 200
    }
}
