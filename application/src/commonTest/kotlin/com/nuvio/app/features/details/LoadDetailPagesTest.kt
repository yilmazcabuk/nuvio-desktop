package com.nuvio.app.features.details

import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.tmdb.TmdbEntityBrowseData
import com.nuvio.app.features.tmdb.TmdbEntityHeader
import com.nuvio.app.features.tmdb.TmdbEntityKind
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LoadDetailPagesTest {
    @Test
    fun posterSettingsAreLoadedOnlyForSuccessfulPages() = runTest {
        var reads = 0
        val pages = LoadDetailPages(
            fetchPerson = { id, crew ->
                if (crew) PersonDetail(id, "name", null, null, null, null, null, null, emptyList(), emptyList())
                else null
            },
            fetchEntity = { kind, id, _, name ->
                TmdbEntityBrowseData(TmdbEntityHeader(id, kind, name, null, null, null, null), emptyList())
            },
            posterPattern = {
                reads++
                "poster"
            },
            applyPersonPosters = { person, pattern -> person.copy(profilePhoto = pattern) },
            applyEntityPosters = { page, pattern -> page.copy(header = page.header.copy(logo = pattern)) },
        )
        assertNull(pages.person(1, false))
        assertEquals(0, reads)
        assertEquals("poster", pages.person(1, true)?.profilePhoto)
        assertEquals("poster", pages.entity(TmdbEntityKind.COMPANY, 2, "movie", "name")?.header?.logo)
        assertEquals(2, reads)
    }

    @Test
    fun onlyNumericTmdbPreviewsNeedAnImdbLookupAndFailuresKeepTheOriginal() = runTest {
        val preview = MetaPreview("tmdb:23", "movie", "Example")
        val converted = resolveDetailPreview(preview) { id, type ->
            assertEquals(23, id)
            assertEquals("movie", type)
            "tt23"
        }
        assertEquals(preview.copy(id = "tt23"), converted)
        assertEquals(converted, resolveDetailPreview(converted) { _, _ -> error("unexpected lookup") })
        assertEquals(preview, resolveDetailPreview(preview) { _, _ -> null })
    }

    @Test
    fun landscapeBackdropsRespectTheArtworkPreferenceExceptForNativeTmdbIds() {
        assertNull(detailBackdropRequest("tt42", "tv", "fr", true, false))
        assertNull(detailBackdropRequest("tmdb:42", "tv", "fr", false, true))
        assertEquals(
            DetailBackdropRequest("tmdb:42", "tv", "fr"),
            detailBackdropRequest("tmdb:42", "tv", "fr", true, false),
        )
    }
}
