package com.nuvio.app.core.deeplink

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppDeepLinkTest {
    @Test
    fun websiteInvitesAreLimitedToTheSecurePartyRoute() {
        val path = listOf("party", "k7m-2qx")
        assertEquals(AppDeepLink.Party("K7M2QX"), routeDeepLink("", "https", "NUVIO.tv", path))
        assertNull(routeDeepLink("", "http", "nuvio.tv", path))
        assertNull(routeDeepLink("", "https", "nuvio.tv.example", path))
        assertNull(routeDeepLink("", "https", "nuvio.tv", listOf("party", "short")))
    }

    @Test
    fun resolvesMediaAliasesAndReservesAuthCallbacks() {
        val params = mapOf("media_type" to "TV", "tmdb_id" to "123")
        assertEquals(AppDeepLink.Meta("series", "tmdb:123"), routeDeepLink("", "nuvio", "meta", emptyList(), params::get))
        assertEquals(AppDeepLink.Meta("movie", "tt1"), routeDeepLink("", "nuvio", "imdb", listOf("film", "imdb:tt1")))
        assertNull(routeDeepLink("nuvio://auth/trakt", "nuvio", "auth", listOf("trakt")))
    }
}
