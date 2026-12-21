package com.nuvio.app.features.simkl

import com.nuvio.app.features.addons.RawHttpResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json

class SimklSyncEngineTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `documented all items fixture decodes flexible ids and nullable fields`() {
        val response = json.decodeFromString<StoredSimklAllItemsResponse>(ALL_ITEMS_FIXTURE).toDomain()

        val show = response.entriesFor(SimklMediaType.SHOWS).single()
        assertEquals("2090", show.media?.ids?.idValue("simkl"))
        assertEquals("153021", show.media?.ids?.idValue("tvdb"))
        assertEquals(SimklListStatus.WATCHING, show.status)
        assertEquals("2026-05-15T00:32:20Z", show.seasons.single().episodes.single().watchedAt)

        val movie = response.entriesFor(SimklMediaType.MOVIES).single()
        assertEquals("238", movie.media?.ids?.idValue("tmdb"))
        assertNull(movie.userRating)
        assertEquals(SimklMediaType.MOVIES, movie.mediaType)
    }

    @Test
    fun `remote applies documented bootstrap delta and reconciliation parameters`() = runBlocking {
        var now = 0L
        val urls = mutableListOf<String>()
        val engine = SimklHttpEngine { _, url, _, _ ->
            urls += url
            RawHttpResponse(200, "", url, "{}", emptyMap())
        }
        val client = SimklApiClient(
            engine = engine,
            accessToken = { "token" },
            onUnauthorized = {},
            nowEpochMs = { now },
            sleep = { duration -> now += duration },
            retryJitterMs = { 0L },
        )
        val remote = SimklApiSyncRemote(client)

        remote.fetchAllItems(SimklAllItemsRequest.Bootstrap(SimklMediaType.SHOWS))
        remote.fetchAllItems(SimklAllItemsRequest.Changes("2026-05-08T14:23:11Z"))
        remote.fetchAllItems(SimklAllItemsRequest.CurrentIds)

        assertFalse("date_from=" in urls[0])
        assertTrue("extended=full" in urls[0])
        assertTrue("episode_watched_at=yes" in urls[0])
        assertTrue("include_all_episodes=yes" in urls[0])
        assertTrue("episode_tvdb_id=yes" in urls[0])
        assertTrue("date_from=2026-05-08T14%3A23%3A11Z" in urls[1])
        assertTrue("extended=full_anime_seasons" in urls[1])
        assertTrue("episode_watched_at=yes" in urls[1])
        assertTrue("episode_tvdb_id=yes" in urls[1])
        assertTrue("include_all_episodes=yes" in urls[1])
        assertTrue("extended=simkl_ids_only" in urls[2])
    }

    @Test
    fun `remote treats top level empty all items variants as empty`() = runBlocking {
        listOf("null", "[]").forEach { body ->
            val engine = SimklHttpEngine { _, url, _, _ ->
                RawHttpResponse(200, "", url, body, emptyMap())
            }
            val client = SimklApiClient(
                engine = engine,
                accessToken = { "token" },
                onUnauthorized = {},
                nowEpochMs = { 0L },
                sleep = {},
                retryJitterMs = { 0L },
            )

            val response = SimklApiSyncRemote(client).fetchAllItems(
                SimklAllItemsRequest.Bootstrap(SimklMediaType.ANIME),
            )

            assertTrue(response.entriesFor(SimklMediaType.ANIME).isEmpty())
            assertTrue(response.presentTypes().isEmpty())
        }
    }

    private companion object {
        const val ALL_ITEMS_FIXTURE = """
            {
              "shows": [{
                "last_watched_at": "2026-05-15T00:35:15Z",
                "user_rating": null,
                "status": "watching",
                "last_watched": "S01E01",
                "watched_episodes_count": 1,
                "total_episodes_count": 177,
                "show": {
                  "title": "The Walking Dead",
                  "year": 2010,
                  "ids": {"simkl": 2090, "imdb": "tt1520211", "tvdb": "153021"}
                },
                "seasons": [{"number": 1, "episodes": [{"number": 1, "watched_at": "2026-05-15T00:32:20Z"}]}]
              }],
              "movies": [{
                "user_rating": null,
                "status": "completed",
                "movie": {
                  "title": "The Godfather",
                  "year": 1972,
                  "ids": {"simkl": 53434, "imdb": "tt0068646", "tmdb": "238"}
                }
              }]
            }
        """
    }
}
