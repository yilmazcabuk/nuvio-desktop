package com.nuvio.app.features.simkl

import com.nuvio.app.features.tracking.TrackingExternalIds
import com.nuvio.app.features.tracking.TrackingMediaKind
import com.nuvio.app.features.tracking.TrackingMediaReference
import com.nuvio.app.features.tracking.TrackingMutationResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SimklMutationProjectionTest {
    private val request = TrackingMediaReference(
        kind = TrackingMediaKind.ANIME,
        title = "Series",
        ids = TrackingExternalIds(imdb = "tt12345", mal = 25, kitsu = 35),
        posterUrl = "https://poster",
    )

    private fun moveTo(status: SimklListStatus) = SimklMutationReceipt(
        result = TrackingMutationResult(1),
        mutation = SimklCommittedMutation.MoveToList(
            listOf(
                SimklResolvedListMutation(
                    request = request,
                    status = status,
                    responseMedia = SimklMedia(ids = mapOf("simkl" to SimklId("7", isText = false))),
                ),
            ),
        ),
    )

    @Test
    fun listMutationKeepsOriginalMetadataAndProjectsTheConfiguredAnimeIdWithoutChangingTheSnapshot() {
        val snapshot = SimklSyncSnapshot(watermark = "v1").applyMutationReceipt(
            moveTo(SimklListStatus.WATCHING), 1_700_000_000_000L, SimklAnimeIdPreference.MAL,
        )
        assertEquals("v1", snapshot.watermark)
        val item = snapshot.toSimklLibraryProjection(SimklAnimeIdPreference.MAL).items.single()
        assertEquals("mal:25", item.id)
        assertEquals("Series", item.name)
        assertEquals("https://poster", item.poster)
        assertEquals("kitsu:35", snapshot.toSimklLibraryProjection(SimklAnimeIdPreference.KITSU).items.single().id)
        assertEquals("anime:simkl:7", snapshot.entries.single().stableKey())
    }

    @Test
    fun movingAnItemOnHoldClearsItsPlaybackAndHidesAliases() {
        val media = request.toSimklMedia()
        val before = SimklSyncSnapshot(
            playback = listOf(
                SimklPlaybackSession(
                    progress = 32.0,
                    pausedAt = "2023-11-14T22:13:20Z",
                    anime = media,
                    episode = SimklPlaybackEpisode(season = 1, number = 2),
                ),
            ),
        )
        val preference = SimklAnimeIdPreference.MAL
        val updated = before.applyMutationReceipt(moveTo(SimklListStatus.ON_HOLD), 1_700_000_100_000L, preference)
        assertTrue(updated.playback.isEmpty())
        val index = updated.hiddenContentIndex(preference)
        assertTrue(index.contains("mal:25"))
        assertTrue(index.contains("tt12345"))
        assertTrue(index.contains("kitsu:35"))
    }
}
