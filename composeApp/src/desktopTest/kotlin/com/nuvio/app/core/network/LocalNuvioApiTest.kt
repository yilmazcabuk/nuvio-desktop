package com.nuvio.app.core.network

import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.NuvioSession
import com.nuvio.app.core.auth.userId
import com.nuvio.app.core.sync.NuvioSettingsApi
import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.sync.LibrarySyncKey
import com.nuvio.app.features.library.sync.SupabaseLibrarySyncAdapter
import com.nuvio.app.features.party.PartyApi
import com.nuvio.app.features.party.PartyChannel
import com.nuvio.app.features.party.PartyIdentity
import com.nuvio.app.features.party.PartyMedia
import com.nuvio.app.features.profiles.NuvioProfileApi
import com.nuvio.app.features.watched.WatchedItem
import com.nuvio.app.features.watching.sync.SupabaseProgressSyncAdapter
import com.nuvio.app.features.watching.sync.SupabaseWatchedSyncAdapter
import com.nuvio.app.features.watchprogress.WatchProgressEntry
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assume.assumeTrue

/** Opt-in integration check against the local development server, never the configured production URL. */
class LocalNuvioApiTest {
    @Test
    fun discoverSignInRestoreAndSync() = runBlocking {
        assumeTrue(System.getenv("NUVIO_LOCAL_API_TEST") == "1")
        val endpoint = "http://localhost:8080"
        val server = ServerDiscoveryService.discover(endpoint).getOrThrow()
        assertTrue(server.isNuvioApi && server.isCustom && server.capabilities.signupEnabled)
        assertEquals(endpoint, server.backendUrl)
        val original = ServerConfigurationRepository.active.value
        check(ServerConfigurationRepository.saveCustom(server))
        try {
            assertEquals(server, ServerConfigurationStorage.loadCustom())
            val health = NuvioApi.request("GET", "/v1/health", authenticated = false)
            assertEquals("healthy", Json.parseToJsonElement(health).jsonObject.getValue("status").jsonPrimitive.content)
            val catalog = NuvioApi.request("GET", "/v1/avatars/catalog", authenticated = false)
            assertTrue(Json.parseToJsonElement(catalog).jsonArray.isNotEmpty())

            val email = "desktop-${UUID.randomUUID()}@example.test"
            val password = UUID.randomUUID().toString()
            val registration = NuvioApi.request("POST", "/v1/auth/signup", buildJsonObject {
                put("email", email)
                put("password", password)
            }, authenticated = false)
            val account = Json.parseToJsonElement(registration).jsonObject
            val user = account.getValue("user").jsonObject
            check(user.getValue("email").jsonPrimitive.content == email)
            val cleanupToken = account.getValue("access_token").jsonPrimitive.content
            try {
                val id = user.getValue("id").jsonPrimitive.content
                AuthRepository.signInWithEmail(email, password).getOrThrow()
                assertEquals(id, AuthRepository.state.value.userId)
                assertEquals(id, NuvioSession.restore(server)?.userId)
                assertTrue(NuvioProfileApi().profiles(id).any { it.profileIndex == 1 })
                verifyLibrarySync()
                verifyWatchSync()
                val settings = buildJsonObject { put("test", true) }
                NuvioSettingsApi.save(1, "desktop", settings)
                assertEquals(settings, NuvioSettingsApi.load(1, "desktop"))
                if (server.capabilities.watchParty && PartyApi.enabled()) verifyPartyConnection()
                NuvioSession.clear(server, revoke = true)
            } finally {
                // Only the token returned by our unique signup may delete this test fixture.
                NuvioApi.request("DELETE", "/v1/auth/me", authenticated = false, server = server, bearer = cleanupToken)
            }
        } finally {
            AuthRepository.prepareForServerSwitch()
            if (original.isCustom) ServerConfigurationRepository.saveCustom(original)
            else ServerConfigurationRepository.useOfficial()
        }
        Unit
    }

    private suspend fun verifyLibrarySync() {
        val library = SupabaseLibrarySyncAdapter
        val item = LibraryItem("test:local", "movie", "Test item", savedAtEpochMs = System.currentTimeMillis())
        val cursor = library.getDeltaCursor(1)
        library.pushItems(1, listOf(item))
        assertEquals(item.id, library.pullSnapshot(1, 50).single().id)
        assertEquals(item.id, library.pullDelta(1, cursor, 50).single().item.id)
        library.deleteItems(1, listOf(LibrarySyncKey(item.id, item.type)))
        assertTrue(library.pullSnapshot(1, 50).isEmpty())
    }

    private suspend fun verifyWatchSync() {
        val now = System.currentTimeMillis()
        val watched = SupabaseWatchedSyncAdapter
        val movie = WatchedItem("test:local", "movie", "Test movie", markedAtEpochMs = now)
        val watchedCursor = watched.getDeltaCursor(1)
        watched.push(1, listOf(movie))
        assertEquals(movie.id, watched.pull(1, 50).single().id)
        assertEquals(movie.id, watched.pullDelta(1, watchedCursor, 50).single().contentId)
        watched.delete(1, listOf(movie))
        assertTrue(watched.pull(1, 50).isEmpty())

        val progress = SupabaseProgressSyncAdapter
        val entry = WatchProgressEntry(
            contentType = "series", parentMetaId = "test:series", parentMetaType = "series",
            videoId = "test:series:1:2", title = "Test episode", seasonNumber = 1, episodeNumber = 2,
            lastPositionMs = 35_000, durationMs = 900_000, lastUpdatedEpochMs = now,
        )
        val progressCursor = progress.getDeltaCursor(1)
        progress.push(1, listOf(entry))
        assertEquals(entry.lastPositionMs, progress.pull(1, null, null).single().position)
        assertEquals(entry.videoId, progress.pullDelta(1, progressCursor, 50).single().videoId)
        progress.delete(1, listOf(entry))
        assertTrue(progress.pull(1, null, null).isEmpty())
    }

    private suspend fun verifyPartyConnection() = coroutineScope {
        val identity = PartyIdentity(UUID.randomUUID().toString(), "Desktop test", null, null, 1)
        val created = PartyApi.create(identity, PartyMedia("movie", "test", "movie"), null)
        val party = requireNotNull(created.party)
        try {
            val channel = PartyChannel(party.id, requireNotNull(created.memberId))
            val presence = CompletableDeferred<Unit>()
            try {
                channel.open(this, onMessage = { _, _ -> }, onConnected = { },
                    onPresence = { _, _ -> presence.complete(Unit) })
                withTimeout(10_000) { presence.await() }
            } finally {
                channel.close()
            }
        } finally {
            PartyApi.end(party.id, identity.deviceId)
        }
    }
}
