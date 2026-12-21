package com.nuvio.app.features.p2p

import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.assertFailsWith
import kotlin.test.Test
import kotlin.test.assertEquals

class TorrentMetadataTest {
    @Test
    fun rejectsMissingMetadataAtDeadlineButPassesEarlierResult() = runTest {
        assertEquals("ready", withP2pMetadataTimeout { "ready" })
        assertFailsWith<P2pStreamingException> {
            withP2pMetadataTimeout { delay(P2pMetadataTimeoutMs + 1L) }
        }
    }
}
