package com.nuvio.app.features.collection

import com.nuvio.app.features.home.MetaPreview
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TmdbCollectionRulesTest {
    private val movie = MetaPreview("42", "movie", "Film", voteCount = 10)
    private val series = movie.copy(type = "series", voteCount = 20)
    private val popular = movie.copy(voteCount = 30)
    private val sort = TmdbCollectionSort.VOTE_COUNT_DESC.value

    @Test
    fun listsRankBeforeRemovingDuplicatesAndPreserveMediaTypes() {
        val page = collectionPage(
            listOf(movie, series, popular), TmdbCollectionSourceType.LIST, sort,
            page = 2, actualPage = 2, totalPages = 3,
        )
        assertEquals(listOf(popular, series), page.items)
        assertEquals(3, page.nextSkip)
    }

    @Test
    fun creditsKeepTheFirstOccurrenceAndAnEmptyPageEndsPagination() {
        val credits = collectionPage(listOf(movie, series, popular), TmdbCollectionSourceType.PERSON, sort)
        assertEquals(listOf(series, movie), credits.items)
        assertNull(credits.nextSkip)
        assertNull(collectionPage(emptyList(), TmdbCollectionSourceType.LIST, sort, totalPages = 3).nextSkip)
    }
}
