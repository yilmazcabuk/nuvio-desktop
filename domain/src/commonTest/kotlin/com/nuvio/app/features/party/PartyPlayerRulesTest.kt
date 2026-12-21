package com.nuvio.app.features.party

import com.nuvio.app.features.details.MetaVideo
import com.nuvio.app.features.player.PlayerPlaybackSnapshot
import com.nuvio.app.features.player.skip.NextEpisodeInfo
import com.nuvio.app.features.servers.ServerItemRef
import com.nuvio.app.features.servers.ServerPlaybackTarget
import com.nuvio.app.features.streams.StreamItem
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PartyPlayerRulesTest {
    @Test
    fun neverOffersLocalOrSplitAudioStreamsOrServerAuthenticationHeaders() {
        val item = StreamItem(addonName = "Addon", addonId = "id")
        val server = item.copy(serverTarget = ServerPlaybackTarget(ServerItemRef("s", "m"), null))
        fun share(stream: StreamItem, url: String = "https://cdn.example/v", audio: String? = null) =
            stream.toPartyStream("key", url, audio, mapOf("Authorization" to "private"), emptyMap(), null, null)
        assertNull(share(server))
        assertNull(share(item, url = "http://localhost:8888/v"))
        assertNull(share(item, audio = "https://cdn.example/audio"))
        assertEquals("Addon", share(item)?.addonName)
    }

    @Test
    fun switchesDirectlyOnlyToTheAiredNextEpisode() {
        val video = MetaVideo("e2", "Episode", season = 1, episode = 2)
        val next = NextEpisodeInfo("e2", 1, 2, "Episode", null, null, null, true, false, null)
        val media = PartyMedia("series", "tt1", "series", season = 1, episode = 2)
        assertEquals(PartyMediaChange.Unchanged, media.changeFrom(media.key, "tt1", true, next, listOf(video)))
        assertEquals(PartyMediaChange.PlayNext, media.changeFrom("old", "tt1", true, next, listOf(video)))
        assertEquals(
            PartyMediaChange.SelectEpisode(video),
            media.changeFrom("old", "tt1", true, next.copy(hasAired = false), listOf(video)),
        )
        assertEquals(PartyMediaChange.DifferentTitle, media.changeFrom("old", "tt2", true, next, listOf(video)))
    }

    @Test
    fun onlyProjectsPlayingPositionAndCapsTheElapsedTime() {
        val playing = PlayerPlaybackSnapshot(isLoading = false, isPlaying = true, playbackSpeed = 1.5f, positionMs = 100)
        assertEquals(250L, playing.projectedPositionMs(100))
        assertEquals(1600L, playing.projectedPositionMs(5000))
        assertEquals(100L, playing.projectedPositionMs(-5))
        assertEquals(100L, playing.copy(isPlaying = false).projectedPositionMs(100))
        assertEquals(100L, playing.copy(isLoading = true).projectedPositionMs(100))
    }

    @Test
    fun leavingThePlayerPausesOnlyWhenNoOtherMemberIsWatching() {
        val media = PartyMedia("movie", "tt1", "movie")
        val playback = PartyPlayback(1, "h", false, 25L, at = 10L)
        val party = ActiveParty("id", "ABC234", "h", "h", emptyList(), emptyMap(), media, 3, true)
        val guest = PartyPresence("g", PartyMemberStatus.Ready, media.key)
        assertTrue(party.shouldPauseOnExit(media.key, playback))
        assertFalse(party.shouldPauseOnExit("another", playback))
        assertFalse(party.shouldPauseOnExit(media.key, playback.copy(paused = true)))
        assertFalse(party.copy(presence = mapOf("g" to guest)).shouldPauseOnExit(media.key, playback))
    }
}
