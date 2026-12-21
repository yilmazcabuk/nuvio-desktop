package com.nuvio.app.features.servers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ServerPreferencesTest {
    @Test
    fun accountSnapshotSkipsMissingAndOversizedCredentials() {
        val connection = ServerConnection("one", "fake", "Box", "https://example.org", "s", "u", "Jim", "ref")
        val snapshot = serverSyncSnapshot(
            profileId = 2,
            version = 6,
            connections = listOf(connection, connection.copy(id = "two"), connection.copy(id = "three")),
            pendingPush = true,
            syncedKeys = null,
        ) {
            when (it.id) {
                "one" -> "a".repeat(1024)
                "two" -> "b".repeat(1025)
                else -> null
            }
        }
        assertTrue(snapshot.pendingPush)
        assertEquals(listOf("one"), snapshot.servers.map { it.id })
    }
}
