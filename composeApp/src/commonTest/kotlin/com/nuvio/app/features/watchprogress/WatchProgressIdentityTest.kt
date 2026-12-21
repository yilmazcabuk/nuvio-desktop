package com.nuvio.app.features.watchprogress

import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.tracking.TrackingProgressSnapshot
import com.nuvio.app.features.tracking.WatchProgressSource
import com.nuvio.app.features.watching.sync.ProgressDeltaEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class WatchProgressIdentityTest {
    @Test
    fun `provider hidden content changes progress ui state without changing entries`() {
        val entry = entry(
            parentMetaId = "show",
            videoId = "show:1:2",
            progressKey = "show-episode",
            lastUpdatedEpochMs = 10L,
        )
        val visible = projectWatchProgressUiState(
            source = WatchProgressSource.SIMKL,
            entries = listOf(entry),
            providerSnapshot = TrackingProgressSnapshot(),
            hasLoadedNuvioRemoteProgress = false,
        )
        val hidden = projectWatchProgressUiState(
            source = WatchProgressSource.SIMKL,
            entries = listOf(entry),
            providerSnapshot = TrackingProgressSnapshot(hiddenContentIds = setOf("show")),
            hasLoadedNuvioRemoteProgress = false,
        )

        assertEquals(visible.entries, hidden.entries)
        assertNotEquals(visible, hidden)
    }

    @Test
    fun `provider change during metadata batch schedules one follow up`() {
        val coordinator = MetadataResolutionRetryCoordinator()

        assertTrue(coordinator.requestForProviders("provider-a"))
        val firstResolution = coordinator.beginResolution("provider-a")
        assertTrue(!coordinator.requestForProviders("provider-b"))

        assertTrue(coordinator.finishResolution(firstResolution, "provider-b"))
        assertTrue(!coordinator.requestForProviders("provider-b"))

        val followUpResolution = coordinator.beginResolution("provider-b")
        assertTrue(!coordinator.finishResolution(followUpResolution, "provider-b"))
    }

    @Test
    fun `provider observed before metadata fetch does not schedule redundant follow up`() {
        val coordinator = MetadataResolutionRetryCoordinator()
        val resolution = coordinator.beginResolution(providerFingerprint = null)

        assertTrue(!coordinator.requestForProviders("provider-a"))
        coordinator.providersObservedBeforeFetch(
            resolutionGeneration = resolution,
            providerFingerprint = "provider-a",
        )

        assertTrue(!coordinator.finishResolution(resolution, "provider-a"))
        assertTrue(!coordinator.requestForProviders("provider-a"))
    }

    @Test
    fun `completion from replaced metadata batch cannot schedule retry`() {
        val coordinator = MetadataResolutionRetryCoordinator()
        val replacedResolution = coordinator.beginResolution("provider-a")
        val activeResolution = coordinator.beginResolution("provider-b")

        assertTrue(!coordinator.finishResolution(replacedResolution, "provider-c"))
        assertTrue(!coordinator.finishResolution(activeResolution, "provider-b"))
    }

    @Test
    fun `legacy payload derives episode progress key and preserves completed position`() {
        val decoded = WatchProgressCodec.decodeEntries(
            """
            {
              "entries": [{
                "contentType": "series",
                "parentMetaId": "show",
                "parentMetaType": "series",
                "videoId": "show:1:2",
                "title": "Show",
                "seasonNumber": 1,
                "episodeNumber": 2,
                "lastPositionMs": 2820000,
                "durationMs": 3000000,
                "lastUpdatedEpochMs": 100
              }]
            }
            """.trimIndent(),
        )

        assertEquals("show_s1e2", decoded.single().progressKey)
        assertEquals(2_820_000L, decoded.single().lastPositionMs)
        assertTrue(decoded.single().isCompleted)
    }

    @Test
    fun `custom progress key round trips byte for byte`() {
        val customKey = "  Remote/KEY:S1E2  "
        val decoded = WatchProgressCodec.decodeEntries(
            WatchProgressCodec.encodeEntries(
                listOf(entry(progressKey = customKey)),
            ),
        )

        assertEquals(customKey, decoded.single().progressKey)
        assertEquals(customKey, decoded.single().resolvedProgressKey())
    }

    @Test
    fun `key-only delta delete preserves its opaque identity`() {
        val event = ProgressDeltaEvent(
            eventId = 7L,
            operation = "delete",
            progressKey = "  Remote/Delete-Key  ",
        )

        assertEquals("  Remote/Delete-Key  ", event.resolvedProgressKey())
        assertEquals("", event.videoId)
    }

    @Test
    fun `codec keeps aliases sharing video id and deduplicates only equal keys`() {
        val sharedVideoId = "shared-video"
        val olderSameKey = entry(
            parentMetaId = "show-a",
            videoId = sharedVideoId,
            progressKey = "opaque-a",
            lastUpdatedEpochMs = 10L,
            lastPositionMs = 100L,
        )
        val newerSameKey = olderSameKey.copy(
            lastUpdatedEpochMs = 20L,
            lastPositionMs = 200L,
        )
        val otherAlias = entry(
            parentMetaId = "show-b",
            videoId = sharedVideoId,
            progressKey = "opaque-b",
            lastUpdatedEpochMs = 15L,
        )

        val decoded = WatchProgressCodec.decodeEntries(
            WatchProgressCodec.encodeEntries(listOf(olderSameKey, otherAlias, newerSameKey)),
        )

        assertEquals(setOf("opaque-a", "opaque-b"), decoded.map { it.resolvedProgressKey() }.toSet())
        assertEquals(200L, decoded.single { it.resolvedProgressKey() == "opaque-a" }.lastPositionMs)
    }

    @Test
    fun `same-key completion tie is independent of input order`() {
        val incomplete = entry(
            progressKey = "opaque",
            lastUpdatedEpochMs = 100L,
            lastPositionMs = 900L,
        )
        val completed = incomplete.copy(isCompleted = true)

        val forward = listOf(incomplete, completed).newestByProgressKey().getValue("opaque")
        val reversed = listOf(completed, incomplete).newestByProgressKey().getValue("opaque")

        assertTrue(forward.isCompleted)
        assertEquals(forward, reversed)
    }

    @Test
    fun `partial metadata enrichment keeps existing nonblank artwork`() {
        val current = entry().copy(
            title = "Existing title",
            logo = "existing-logo",
            poster = "existing-poster",
            background = null,
        )

        val enriched = enrichWatchProgressEntry(
            current = current,
            meta = MetaDetails(
                id = "show",
                type = "series",
                name = "",
                logo = null,
                poster = "",
                background = "new-background",
            ),
        )

        assertEquals("Existing title", enriched.title)
        assertEquals("existing-logo", enriched.logo)
        assertEquals("existing-poster", enriched.poster)
        assertEquals("new-background", enriched.background)
    }

    @Test
    fun `placeholder id title still requests metadata when artwork exists`() {
        val placeholder = entry().copy(
            title = "show",
            poster = "poster",
            background = "background",
        )
        val enriched = placeholder.copy(title = "Resolved Show")

        assertTrue(placeholder.needsRemoteMetadataEnrichment())
        assertTrue(!enriched.needsRemoteMetadataEnrichment())
    }

    @Test
    fun `video id compatibility projection rejects ambiguous aliases and contextual lookup resolves them`() {
        val older = entry(
            parentMetaId = "show-a",
            videoId = "shared-video",
            progressKey = "opaque-a",
            lastUpdatedEpochMs = 10L,
        )
        val newer = entry(
            parentMetaId = "show-b",
            videoId = "shared-video",
            progressKey = "opaque-b",
            lastUpdatedEpochMs = 20L,
        )
        val state = WatchProgressUiState(entries = listOf(older, newer))

        assertTrue("shared-video" !in state.byVideoId)
        assertEquals(
            "opaque-a",
            state.progressForVideo(
                videoId = "shared-video",
                parentMetaId = "show-a",
            )?.resolvedProgressKey(),
        )
        assertEquals(setOf("opaque-a", "opaque-b"), state.byProgressKey.keys)
    }

    @Test
    fun `contextual lookup rejects episodes that remain ambiguous within the same parent`() {
        val episodeOne = entry(
            parentMetaId = "show",
            videoId = "shared-video",
            progressKey = "episode-one",
            lastUpdatedEpochMs = 10L,
        ).copy(episodeNumber = 1)
        val episodeTwo = episodeOne.copy(
            progressKey = "episode-two",
            episodeNumber = 2,
            lastUpdatedEpochMs = 20L,
        )
        val state = WatchProgressUiState(entries = listOf(episodeOne, episodeTwo))

        assertEquals(
            null,
            state.progressForVideo(
                videoId = "shared-video",
                parentMetaId = "show",
            ),
        )
        assertEquals(
            null,
            state.progressForVideo(
                videoId = "shared-video",
                parentMetaId = "show",
                seasonNumber = 1,
            ),
        )
        assertEquals(
            "episode-two",
            state.progressForVideo(
                videoId = "shared-video",
                parentMetaId = "show",
                seasonNumber = 1,
                episodeNumber = 2,
            )?.resolvedProgressKey(),
        )
    }

    private fun entry(
        parentMetaId: String = "show",
        videoId: String = "show:1:2",
        progressKey: String? = null,
        lastUpdatedEpochMs: Long = 10L,
        lastPositionMs: Long = 100L,
    ): WatchProgressEntry =
        WatchProgressEntry(
            contentType = "series",
            parentMetaId = parentMetaId,
            parentMetaType = "series",
            videoId = videoId,
            title = "Show",
            seasonNumber = 1,
            episodeNumber = 2,
            lastPositionMs = lastPositionMs,
            durationMs = 1_000L,
            lastUpdatedEpochMs = lastUpdatedEpochMs,
            progressKey = progressKey,
        )
}
