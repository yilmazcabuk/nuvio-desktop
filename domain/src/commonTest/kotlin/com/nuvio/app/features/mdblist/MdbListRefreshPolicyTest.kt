package com.nuvio.app.features.mdblist

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MdbListRefreshPolicyTest {
    @Test
    fun journalChangesAffectWatchHistoryAndRatingsOnly() {
        val before = object : MdbListActivityLog { override val values = mapOf("journal_at" to "1") }
        val after = object : MdbListActivityLog { override val values = mapOf("journal_at" to "2") }
        assertTrue(after.watchedChanged(before))
        assertTrue(after.ratingsChanged(before))
        assertFalse(after.playbackChanged(before))
        assertFalse(after.droppedChanged(before))
        assertTrue(mdbListJournalExpired(30L * 86_400_000, 0L))
        assertTrue(mdbListJournalExpired(0L, 1L))
        assertFalse(mdbListJournalExpired(1L, 0L))
    }
}
