package com.nuvio.app.features.mdblist

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ReadMdbListPagesTest {
    @Test
    fun discardsPartialJournalAndRejectsCursorLoops() = runTest {
        val journal = readMdbListPages(true) { position ->
            if (position.cursor == null) MdbListPage(listOf("first"), nextCursor = "next")
            else MdbListPage(listOf("second"), requiresFullSync = true)
        }
        assertTrue(journal.requiresFullSync && journal.items.isEmpty())
        assertFailsWith<MdbListDecodingException> {
            readMdbListPages(false) { MdbListPage(listOf("entry"), nextCursor = "same") }
        }
    }
}
