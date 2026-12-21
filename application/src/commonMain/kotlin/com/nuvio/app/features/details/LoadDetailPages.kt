package com.nuvio.app.features.details

import com.nuvio.app.features.home.MetaPreview
import com.nuvio.app.features.tmdb.TmdbEntityBrowseData
import com.nuvio.app.features.tmdb.TmdbEntityKind

class LoadDetailPages(
    private val fetchPerson: suspend (Int, Boolean) -> PersonDetail?,
    private val fetchEntity: suspend (TmdbEntityKind, Int, String, String) -> TmdbEntityBrowseData?,
    private val posterPattern: suspend () -> String,
    private val applyPersonPosters: (PersonDetail, String) -> PersonDetail,
    private val applyEntityPosters: (TmdbEntityBrowseData, String) -> TmdbEntityBrowseData,
) {
    suspend fun person(id: Int, preferCrew: Boolean): PersonDetail? =
        withPosters(fetchPerson(id, preferCrew), applyPersonPosters)

    suspend fun entity(
        kind: TmdbEntityKind,
        id: Int,
        sourceType: String,
        fallbackName: String,
    ): TmdbEntityBrowseData? =
        withPosters(fetchEntity(kind, id, sourceType, fallbackName), applyEntityPosters)

    private suspend fun <Page : Any> withPosters(page: Page?, apply: (Page, String) -> Page): Page? {
        if (page == null) return null
        val pattern = posterPattern()
        return if (pattern.isBlank()) page else apply(page, pattern)
    }
}

suspend fun resolveDetailPreview(
    preview: MetaPreview,
    tmdbToImdb: suspend (Int, String) -> String?,
): MetaPreview {
    if (!preview.id.startsWith("tmdb:")) return preview
    val tmdbId = preview.id.removePrefix("tmdb:").toIntOrNull() ?: return preview
    val imdbId = tmdbToImdb(tmdbId, preview.type) ?: return preview
    return preview.copy(id = imdbId)
}
