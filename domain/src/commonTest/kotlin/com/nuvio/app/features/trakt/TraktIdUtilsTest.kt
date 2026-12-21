package com.nuvio.app.features.trakt

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TraktIdUtilsTest {

    @Test
    fun `parse content ids supports imdb tmdb trakt and numeric aliases`() {
        assertEquals(TraktIds(imdb = "tt1234567"), parseTraktIds("tt1234567:movie"))
        assertEquals(TraktIds(tmdb = 42), parseTraktIds("tmdb:42"))
        assertEquals(TraktIds(trakt = 99), parseTraktIds("trakt:99"))
        assertEquals(TraktIds(trakt = 77), parseTraktIds("77:show"))
    }

    @Test
    fun `normalize content id prefers imdb then tmdb then trakt then fallback`() {
        assertEquals(
            "tt1234567",
            normalizeTraktContentId(TraktIds(trakt = 99, imdb = "tt1234567", tmdb = 42), fallback = "fallback"),
        )
        assertEquals("tmdb:42", normalizeTraktContentId(TraktIds(trakt = 99, tmdb = 42)))
        assertEquals("trakt:99", normalizeTraktContentId(TraktIds(trakt = 99)))
        assertEquals("fallback", normalizeTraktContentId(TraktIds(), fallback = "fallback"))
    }

    @Test
    fun `external ids report slug-only identifiers as present`() {
        assertTrue(TraktIds(slug = "favorites").hasAnyId())
        assertTrue(TraktIds(tmdb = 42).hasAnyId())
        assertFalse(TraktIds().hasAnyId())
    }
}
