package com.nuvio.app.features.tmdb

import com.nuvio.app.features.details.MetaTrailer
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class LoadTrailersTest {
    @Test
    fun retainsTitleVersionOfDuplicatesAndOrdersBySeasonThenLanguage() = runTest {
        val primary = MetaTrailer("1", "main", "Main", "YouTube")
        val trailers = loadTrailers("de-DE", "Trailer", { 2 }) { season ->
            if (season == null) {
                listOf(primary, primary.copy(key = "ignored", site = "Other"))
            } else {
                if (season == 1) delay(10)
                listOf(
                    primary.copy(seasonNumber = season),
                    primary.copy(key = "en$season", seasonNumber = season, iso6391 = "en"),
                    primary.copy(key = "de$season", seasonNumber = season, iso6391 = "de"),
                )
            }
        }
        assertEquals(listOf("de2", "en2", "de1", "en1", "main"), trailers.map { it.key })
    }
}
