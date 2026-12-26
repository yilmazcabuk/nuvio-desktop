package com.nuvio.app.core.rust

import com.nuvio.app.core.auth.formatDeviceLinkCode
import com.nuvio.app.core.auth.formatDeviceName
import com.nuvio.app.core.media.isEpisodicType
import com.nuvio.app.core.network.isPublicServerHost
import com.nuvio.app.core.network.isRetryableBackendResponse
import com.nuvio.app.core.network.isSafeBackendRetryRequest
import com.nuvio.app.core.network.shouldApplyBackendCooldown
import com.nuvio.app.core.poster.CustomPosterUrlResolver
import com.nuvio.app.core.time.isoDateFromEpochDay
import com.nuvio.app.core.time.isoEpochDay
import com.nuvio.app.core.time.isoUtcTimestamp
import com.nuvio.app.core.time.parseZonedIsoDateTimeToEpochMs
import com.nuvio.app.core.ui.CustomThemeColors
import org.junit.Assume.assumeTrue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NuvioCoreRustBridgeTest {
    private val hasNativeLibrary =
        !System.getProperty("nuvio.core.lib").isNullOrBlank() ||
            javaClass.getResource("/native/windows/nuvio_core_ffi.dll") != null

    @Test
    fun probeMatchesWindowsBuildContents() {
        assertEquals(hasNativeLibrary, NuvioCoreRustBridge.isAvailable)
        if (!hasNativeLibrary) assertNull(NuvioCoreRustBridge.version())
    }

    @Test
    fun loadsRustCoreAndMatchesKotlinDomainBehavior() {
        assumeTrue("Optional nuvio_core_ffi.dll is absent", hasNativeLibrary)
        assertNotNull(NuvioCoreRustBridge.version())

        assertEquals(
            formatDeviceLinkCode("ab-c1234"),
            NuvioCoreRustBridge.formatDeviceLinkCode("ab-c1234"),
        )
        assertEquals(
            formatDeviceName("Google", "google Pixel 9", "Fallback"),
            NuvioCoreRustBridge.formatDeviceName("Google", "google Pixel 9", "Fallback"),
        )
        assertEquals(
            formatDeviceName("", "", "Desktop"),
            NuvioCoreRustBridge.formatDeviceName("", "", "Desktop"),
        )

        assertEquals("series".isEpisodicType(includeAnime = true), NuvioCoreRustBridge.isEpisodicType("series", true))
        assertEquals("anime".isEpisodicType(includeAnime = false), NuvioCoreRustBridge.isEpisodicType("anime", false))
        assertEquals("movie".isEpisodicType(includeAnime = true), NuvioCoreRustBridge.isEpisodicType("movie", true))
        assertEquals((null as String?).isEpisodicType(includeAnime = true), NuvioCoreRustBridge.isEpisodicType(null, true))

        assertEquals(
            CustomThemeColors.decode("#112233,#aabbcc,ffffff").encode(),
            NuvioCoreRustBridge.normalizeCustomThemeColors("#112233,#aabbcc,ffffff"),
        )
        assertEquals(
            CustomThemeColors.decode("invalid").encode(),
            NuvioCoreRustBridge.normalizeCustomThemeColors("invalid"),
        )

        val pattern = "https://api.ratingposterdb.com/key/imdb/poster-default/%7Bimdb_id%7D.jpg"
        val ids = CustomPosterUrlResolver.extractIds("tmdb:1396")
        assertEquals(
            CustomPosterUrlResolver.resolve(pattern, ids, "series", "poster"),
            NuvioCoreRustBridge.resolveCustomPosterUrl(pattern, "tmdb:1396", null, "series", "poster"),
        )
        assertNull(
            NuvioCoreRustBridge.resolveCustomPosterUrl(
                "https://img.example.com/{imdb_id}.jpg",
                "srv1:abc:123",
                null,
                "movie",
                "poster",
            ),
        )

        assertEquals(
            "https://nuvio.example.com/sub/.well-known/nuvio",
            NuvioCoreRustBridge.resolveDiscoveryUrl("nuvio.example.com/sub/"),
        )
        assertEquals(
            """{"kind":"party","code":"ABC234"}""",
            NuvioCoreRustBridge.routeDeepLinkJson(
                url = "https://nuvio.tv/party/ab-c234",
                protocol = "https",
                authority = "nuvio.tv",
                segmentsJson = """["party","ab-c234"]""",
            ),
        )
    }

    @Test
    fun statefulHandlesAndAsyncHttpCallbacksWorkOverJna() {
        assumeTrue("Optional nuvio_core_ffi.dll is absent", hasNativeLibrary)
        assertEquals(isRetryableBackendResponse(429), NuvioCoreRustBridge.isRetryableBackendResponse(429))
        assertEquals(shouldApplyBackendCooldown(503, "5"), NuvioCoreRustBridge.shouldApplyBackendCooldown(503, "5"))
        assertEquals(
            isSafeBackendRetryRequest("POST", "/rest/v1/rpc/sync_pull_library"),
            NuvioCoreRustBridge.isSafeBackendRetryRequest("POST", "/rest/v1/rpc/sync_pull_library"),
        )
        assertEquals(
            isPublicServerHost("http://192.168.1.5:8080"),
            NuvioCoreRustBridge.isPublicServerHost("http://192.168.1.5:8080"),
        )
        assertEquals(
            parseZonedIsoDateTimeToEpochMs("2026-01-02T01:00:00+02:00"),
            NuvioCoreRustBridge.parseZonedIsoDateTimeEpochMs("2026-01-02T01:00:00+02:00"),
        )
        assertNull(NuvioCoreRustBridge.isoEpochDay("invalid"))
        assertEquals(isoEpochDay("2026-05-10"), NuvioCoreRustBridge.isoEpochDay("2026-05-10"))
        assertEquals(isoDateFromEpochDay(0L), NuvioCoreRustBridge.isoDateFromEpochDay(0L))
        assertEquals(isoUtcTimestamp(-1L), NuvioCoreRustBridge.isoUtcTimestamp(-1L))
        assertEquals(2025, NuvioCoreRustBridge.extractReleaseYear("2025-11-03T18:00:00Z"))
        assertEquals("home_layout_3", NuvioCoreRustBridge.profileScopedKey("home_layout", 3))
        assertEquals(
            """{"ui":"compact"}""",
            NuvioCoreRustBridge.withoutProfileCredentialsJson(
                "debrid_settings",
                """{"debrid_torbox_api_key":"secret","ui":"compact"}""",
            ),
        )
        assertTrue(
            NuvioCoreRustBridge.classifySessionIssueJson(400, "JWT expired")
                .orEmpty()
                .contains("\"token_expired\":true"),
        )

        NuvioCoreRustBridge.createUrlRouter()!!.use { router ->
            router.handleUrl("nuvio://auth/trakt")
            assertNull(router.pendingJson())
            router.handleUrl("https://nuvio.tv/party/ab-c234")
            val pending = router.pendingJson()
            assertEquals("""{"kind":"party","code":"ABC234"}""", pending)
            router.markConsumed(pending!!)
            assertNull(router.pendingJson())
        }

        NuvioCoreRustBridge.createRuntime()!!.use { rt ->
            NuvioCoreRustBridge.createBackendCooldown()!!.use { cd ->
                cd.clear()
                cd.awaitPermission(rt)
            }

            val discoveryJson = rt.discoverServer("self.example.com") { reqJson ->
                assertTrue(reqJson.contains("https://self.example.com/.well-known/nuvio"))
                """{
                    "status": 200,
                    "url": "https://self.example.com/.well-known/nuvio",
                    "headers": {},
                    "body": "{\"version\":2,\"service\":\"nuvio\",\"api_version\":\"v1\",\"self_hosted\":true,\"backend_url\":\"https://self.example.com\",\"capabilities\":{\"email_password_auth\":true}}"
                }"""
            }
            assertNotNull(discoveryJson)
            assertTrue(discoveryJson.contains("\"ok\":true"), "Discovery failed: $discoveryJson")

            val serverJson = """{
                "backend_url": "https://self.example.com",
                "publishable_key": "",
                "capabilities": {"email_password_auth": true, "tv_login": false, "watch_party": false, "signup_enabled": true, "voice_chat": false},
                "is_custom": true,
                "discovery_url": null,
                "fallback_backend_url": null,
                "discovery_version": 2,
                "api_version": "v1",
                "is_nuvio_api": true,
                "is_secure": true
            }"""
            val apiJson = rt.apiRequest(serverJson, "GET", "/v1/sync/overview", bearerToken = "tok123") { reqJson ->
                assertTrue(reqJson.contains("Bearer tok123"))
                """{
                    "status": 200,
                    "url": "https://self.example.com/v1/sync/overview",
                    "headers": {},
                    "body": "{\"profiles\":[]}"
                }"""
            }
            assertNotNull(apiJson)
            assertTrue(apiJson.contains("\"ok\":true"), "API request failed: $apiJson")
        }
    }
}
