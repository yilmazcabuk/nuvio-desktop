package com.nuvio.app.features.trakt

import kotlinx.serialization.Serializable

@Serializable
internal data class TraktExternalIds(
    override val trakt: Int? = null,
    override val imdb: String? = null,
    override val tmdb: Int? = null,
    override val slug: String? = null,
) : TraktIdentifierSet

internal fun parseTraktContentIds(contentId: String?): TraktExternalIds =
    parseTraktIds(contentId).let { TraktExternalIds(it.trakt, it.imdb, it.tmdb, it.slug) }
