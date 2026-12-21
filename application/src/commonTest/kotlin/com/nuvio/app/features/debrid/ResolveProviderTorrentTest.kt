package com.nuvio.app.features.debrid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class ResolveProviderTorrentTest {
    @Test
    fun unsuccessfulOrCancelledTorrentsAreDiscardedButSuccessfulOnesAreKept() = runTest {
        var removed = 0
        suspend fun resolve(download: () -> DebridDownload?) = resolveProviderTorrent(
            create = { TorrentCreation("id", DirectDebridResolveResult.Error) },
            selectFile = { DebridTorrentFile(1, "name", 2L) },
            download = { _, _ -> download() },
            discard = { removed++ },
        )
        assertEquals(DirectDebridResolveResult.Stale, resolve { null })
        assertFailsWith<CancellationException> { resolve { throw CancellationException() } }
        assertEquals(DirectDebridResolveResult.Success("url", "name", 2L), resolve { DebridDownload("url") })
        assertEquals(2, removed)
    }

    @Test
    fun failedSelectionStopsBeforeRequestingARestrictedLink() = runTest {
        assertEquals(null, requestSelectedDownload(
            select = { false }, link = { error("unexpected link") }, unrestrict = { error("unexpected download") },
        ))
    }
}
