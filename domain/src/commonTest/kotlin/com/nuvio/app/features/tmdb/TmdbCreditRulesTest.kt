package com.nuvio.app.features.tmdb

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TmdbCreditRulesTest {
    private val creator = TmdbCreditPerson(1, "佐藤", "佐藤")
    private val director = TmdbCreditPerson(2, "Director", job = "director")
    private val writer = TmdbCreditPerson(3, "Writer", job = "Screenplay")
    private val cast = listOf(
        TmdbCreditPerson(4, "Actor", character = "  Lead "),
        TmdbCreditPerson(5, "actor", character = "lead", photo = "portrait"),
        TmdbCreditPerson(6, "Actor", character = "Villain"),
    )

    private fun TmdbPeople.resolve(type: String) =
        resolve(type, "tr-TR", mapOf(1 to "Sato"), "Creator", "Director", "Writer")

    @Test
    fun creditsPrioritizeTvCreatorsAndFilmDirectorsAndFillMissingPhotos() {
        val credits = TmdbPeople(listOf(creator), cast, listOf(writer, director))
        val show = credits.resolve("tv")
        assertEquals(listOf("Sato"), show.directors)
        assertEquals(listOf("Creator", "Lead", "Villain"), show.people.map { it.role })
        assertEquals("portrait", show.people[1].photo)
        assertEquals(4, show.people[1].tmdbId)
        assertTrue(show.writers.isEmpty())
        val film = credits.resolve("movie")
        assertEquals(listOf("Director"), film.directors)
        assertEquals("Director", film.people.first().role)
        assertTrue(film.writers.isEmpty())
        val missing = credits.copy(creators = emptyList()).resolve("tv")
        assertEquals(listOf("Writer"), missing.writers)
        assertTrue(missing.directors.isEmpty())
    }

    @Test
    fun englishCreditFallbackHonorsPreferredLanguageAndGivesCreatorNamesPrecedence() {
        val credits = TmdbPeople(listOf(creator), emptyList(), emptyList())
        assertTrue(credits.needsEnglishNames("tr-TR"))
        assertFalse(credits.needsEnglishNames("en-US"))
        assertFalse(credits.needsEnglishNames("ja-JP"))
        val names = TmdbPeople(
            listOf(creator.copy(name = " Sato ")), listOf(creator.copy(name = "First")), listOf(creator.copy(name = "Second")),
        )
        assertEquals(mapOf(1 to "Sato"), names.englishNamesById())
    }

    @Test
    fun regionRatingChecksLocalThenAmericanThenBritishThenFirstNonblank() {
        val regions = listOf(
            TmdbRegionalRatings("JP", listOf("G")),
            TmdbRegionalRatings("gb", listOf(" 12 ")),
            TmdbRegionalRatings("US", listOf(null, "PG-13")),
            TmdbRegionalRatings("TR", listOf("", " 13+ ")),
        )
        assertEquals("13+", selectTmdbAgeRating("tr", regions))
        assertEquals("PG-13", selectTmdbAgeRating("fr", regions))
        assertEquals("12", selectTmdbAgeRating("fr", regions.take(2)))
        assertEquals("G", selectTmdbAgeRating("fr", regions.take(1)))
        assertNull(selectTmdbAgeRating("fr", emptyList()))
    }

    @Test
    fun productionFactsFallBackToSeriesFieldsWithoutOverwritingFilmValues() {
        val facts = TmdbProductionFacts(" ", " Title ", null, "Original", null, "2024", " 2025 ", null, listOf(52), listOf(null, " "), listOf("FR"))
        assertEquals("Title", facts.localizedTitle)
        assertEquals("Original", facts.original)
        assertEquals("2024", facts.releaseInfo)
        assertEquals("2025", facts.lastAirDateFor("tv"))
        assertNull(facts.lastAirDateFor("movie"))
        assertEquals(listOf("FR"), facts.countries)
        assertEquals(52, facts.runtimeMinutes)
        val movie = facts.copy(title = "Film", releaseDate = "1990", runtime = 80, productionCountries = listOf(" DE "))
        assertEquals("Film", movie.localizedTitle)
        assertEquals("1990", movie.releaseInfo)
        assertEquals(80, movie.runtimeMinutes)
        assertEquals(listOf("DE"), movie.countries)
    }
}
