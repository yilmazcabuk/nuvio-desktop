package com.nuvio.app.features.party

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ManagePartyChatTest {
    private val room = PartyChatRoom("room", "me", listOf(PartyMember("me", "Alice")))

    private class Remote : PartyChatRemote {
        val cursors = mutableListOf<Long?>()
        val attempts = mutableListOf<Pair<String, String>>()
        var page: List<PartyChatMessage>? = emptyList()
        var send: suspend () -> PartyChatMessage? = { null }

        override suspend fun history(partyId: String, after: Long?): List<PartyChatMessage>? {
            cursors += after
            return page
        }

        override suspend fun send(partyId: String, body: String, clientId: String): PartyChatMessage? {
            attempts += clientId to body
            return send()
        }
    }

    private fun received(id: Long, memberId: String = "other", clientId: String? = null) =
        PartyChatMessage("id:$id", id, memberId, "Member", null, null, "text", 100, false, clientId)

    @Test
    fun optimisticSendCanBeRetriedWithoutCreatingADuplicate() = runTest {
        val remote = Remote()
        val chat = ManagePartyChat(this, remote, nowMs = { 123 }, newClientId = { "key" })
        chat.start(room)
        chat.send("  ")
        chat.send("  " + "x".repeat(510))
        runCurrent()
        val pending = chat.messages.value.single()
        assertEquals(PartyChatStatus.Failed, pending.status)
        assertEquals("Alice", pending.name)
        assertEquals(123L, pending.sentAt)
        assertEquals("x".repeat(500), pending.body)
        remote.send = { received(1, "me", "key") }
        chat.retry("key")
        runCurrent()
        chat.retry("key")
        chat.receive(received(1, "me", "key"))
        runCurrent()
        assertEquals(List(2) { "key" to pending.body }, remote.attempts)
        assertEquals(PartyChatStatus.Sent, chat.messages.value.single().status)
        assertEquals("key", chat.messages.value.single().key)
        assertEquals(0, chat.unread.value)
    }

    @Test
    fun catchUpUsesTheLastIdAndDoesNotCountOwnOrDuplicateMessages() = runTest {
        val remote = Remote().apply { page = listOf(received(1)) }
        val chat = ManagePartyChat(this, remote, nowMs = { 1 }, newClientId = { "key" })
        chat.start(room)
        runCurrent()
        assertEquals(0, chat.unread.value)
        remote.page = listOf(received(2), received(3, "me"), received(4, "me2"))
        chat.start(room.copy(memberId = "me2"))
        chat.receive(received(2))
        runCurrent()
        assertEquals(listOf(null, 1L), remote.cursors)
        assertEquals(1, chat.unread.value)
        assertTrue(chat.messages.value.takeLast(2).all { it.mine })
        chat.setOpen(true)
        chat.receive(received(5))
        runCurrent()
        assertEquals(0, chat.unread.value)
        assertEquals(5, chat.messages.value.size)
    }

    @Test
    fun refreshAutomaticallyRetriesFailedMessagesAndStopClearsTheDraft() = runTest {
        val remote = Remote().apply { send = { error("offline") } }
        var draft = ""
        val chat = ManagePartyChat(this, remote, { 1 }, { "key" }, clearDraft = { draft = "" })
        chat.start(room)
        chat.send("try")
        runCurrent()
        assertEquals(PartyChatStatus.Failed, chat.messages.value.single().status)
        remote.send = { received(2, "me", "key") }
        draft = "typing"
        chat.refresh()
        runCurrent()
        assertEquals(2, remote.attempts.size)
        assertEquals(PartyChatStatus.Sent, chat.messages.value.single().status)
        assertEquals("typing", draft)
        chat.stop()
        runCurrent()
        assertEquals("", draft)
        assertTrue(chat.messages.value.isEmpty())
    }

    @Test
    fun delayedAcknowledgmentCannotLeakIntoAnotherRoom() = runTest {
        val reply = CompletableDeferred<PartyChatMessage>()
        val remote = Remote().apply { send = { reply.await() } }
        val chat = ManagePartyChat(this, remote, nowMs = { 1 }, newClientId = { "key" })
        chat.start(room)
        chat.send("hello")
        runCurrent()
        assertEquals(PartyChatStatus.Sending, chat.messages.value.single().status)
        chat.start(room.copy(partyId = "new"))
        runCurrent()
        reply.complete(received(1, "me", "key"))
        runCurrent()
        assertTrue(chat.messages.value.isEmpty())
    }
}
