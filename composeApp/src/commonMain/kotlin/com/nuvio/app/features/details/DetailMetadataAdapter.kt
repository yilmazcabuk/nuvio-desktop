package com.nuvio.app.features.details

import com.nuvio.app.core.poster.CustomPosterScreen
import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.poster.withCustomPosterUrls
import com.nuvio.app.features.tmdb.TmdbMetadataService
import com.nuvio.app.features.tmdb.TmdbService

internal val detailPages = LoadDetailPages(
    fetchPerson = TmdbMetadataService::fetchPersonDetail,
    fetchEntity = TmdbMetadataService::fetchEntityBrowse,
    posterPattern = {
        CustomPosterUrlRepository.ensureLoaded()
        CustomPosterUrlRepository.patternForScreen(CustomPosterScreen.DETAILS)
    },
    applyPersonPosters = { person, pattern -> person.withCustomPosterUrls(pattern) },
    applyEntityPosters = { entity, pattern -> entity.withCustomPosterUrls(pattern) },
)

internal val detailImdbLookup: suspend (Int, String) -> String? = TmdbService::tmdbToImdb

internal suspend fun loadDetailBackdrop(request: DetailBackdropRequest): String? =
    TmdbMetadataService.fetchLocalizedBackdrop(request.id, request.type, request.language)
