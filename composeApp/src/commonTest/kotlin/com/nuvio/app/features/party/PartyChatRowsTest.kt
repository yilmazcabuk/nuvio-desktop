package com.nuvio.app.features.party

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PartyChatRowsTest {
    private fun sent(
        id: Long,
        memberId: String = "b",
        mine: Boolean = false,
        sentAt: Long = 1_000_000L + id * 1_000L,
        clientId: String? = null,
    ) = PartyChatMessage(
        key = "id:$id",
        id = id,
        memberId = memberId,
        name = memberId,
        avatarUrl = null,
        avatarColor = null,
        body = "message $id",
        sentAt = sentAt,
        mine = mine,
        clientId = clientId,
    )

    @Test
    fun rowsGroupConsecutiveMessagesFromTheSameSender() {
        val messages = listOf(
            sent(1, memberId = "b"),
            sent(2, memberId = "b"),
            sent(3, memberId = "c"),
            sent(4, memberId = "a", mine = true),
            sent(5, memberId = "a2", mine = true),
        )
        val rows = partyChatRows(messages)
        assertEquals(listOf(true, false, true, true, false), rows.map { it.startsGroup })
        assertEquals(listOf(false, true, true, false, true), rows.map { it.endsGroup })
    }

    @Test
    fun timeLabelShowsOnFirstMessageAndAfterLongGaps() {
        val start = 5_000_000L
        val messages = listOf(
            sent(1, sentAt = start),
            sent(2, sentAt = start + 60_000L),
            sent(3, sentAt = start + 60_000L + 11 * 60_000L),
        )
        val rows = partyChatRows(messages)
        assertEquals(listOf(true, false, true), rows.map { it.showTime })
        assertTrue(rows[2].startsGroup)
        assertTrue(rows[1].endsGroup)
        assertFalse(rows[0].endsGroup)
    }
}
