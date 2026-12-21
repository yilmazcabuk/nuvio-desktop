package com.nuvio.app.features.servers

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class SyncedServersTest {
    private fun synced(id: String, server: String, token: String = "token-$id") = SyncedServer(
        id = id,
        providerId = "fake",
        name = "Box",
        address = "https://fake.example",
        remoteServerId = server,
        remoteUserId = "user-1",
        userName = "viewer",
        token = token,
        libraries = listOf(SyncedLibrary("10", "Movies", "movie", selected = true)),
    )

    @Test
    fun firstMergeKeepsLocalIdsAndUnsyncedLocalServers() {
        val merged = mergeSyncedServers(
            local = listOf(synced("local-a", "s1", token = "old"), synced("local-c", "s3")),
            remote = listOf(synced("remote-a", "s1", token = "new"), synced("remote-b", "s2")),
            syncedKeys = null,
        )

        assertEquals(listOf("local-a", "remote-b", "local-c"), merged.map { it.id })
        assertEquals("new", merged.first().token)
    }

    @Test
    fun keepsLocalImportSettingWhenRemoteHasNone() {
        val merged = mergeSyncedServers(
            local = listOf(synced("local-a", "s1").copy(importWatchState = true)),
            remote = listOf(synced("remote-a", "s1"), synced("remote-b", "s2").copy(importWatchState = false)),
            syncedKeys = null,
        )

        assertEquals(listOf(true, false), merged.map { it.importWatchState })
        assertFalse(merged.last().toConnection("c", "k").importWatchState)
    }

    @Test
    fun laterMergesDropServersRemovedElsewhere() {
        val local = listOf(synced("a", "s1"), synced("b", "s2"), synced("c", "s3"))
        val syncedKeys = setOf(synced("a", "s1").key, synced("b", "s2").key)

        val merged = mergeSyncedServers(local, remote = listOf(synced("a", "s1")), syncedKeys)

        assertEquals(listOf("a", "c"), merged.map { it.id })
    }

    @Test
    fun refreshedLibrariesKeepExistingChoicesAndEnableOnlyNewLibrariesByDefault() {
        val movies = ServerLibrary("1", "Movies", ServerMediaKind.MOVIE, selected = false)
        val updated = mergeLibraries(
            previous = listOf(movies),
            current = listOf(movies.copy(name = "Films", selected = true), movies.copy(id = "2")),
        )
        assertEquals(listOf("Films", "Movies"), updated.map { it.name })
        assertEquals(listOf(false, true), updated.map { it.selected })
    }
}
