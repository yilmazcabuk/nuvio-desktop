package com.nuvio.app.features.usenet

import io.ktor.http.URLBuilder
import io.ktor.http.Url
import io.ktor.http.appendPathSegments

/**
 * The Newznab endpoint: [UsenetIndexer.apiUrl] with [UsenetIndexer.apiPath] appended, keeping the
 * URL's query parameters. A URL that already ends with the path is used as is, so a pasted
 * complete endpoint still works.
 */
internal fun UsenetIndexer.endpointUrl(): Url? {
    val url = httpUrlOrNull(apiUrl) ?: return null
    val path = apiPath.trim().trim('/')
    if (path.isEmpty()) return url
    val segments = path.split('/')
    if (url.segments.takeLast(segments.size) == segments) return url
    return URLBuilder(url).appendPathSegments(segments).build()
}

/** [endpointUrl] as text; the URL as entered while it is invalid or has no path to add. */
internal val UsenetIndexer.endpoint: String
    get() = if (apiPath.isBlank()) apiUrl else endpointUrl()?.toString() ?: apiUrl

/**
 * What an indexer's state is kept under: a hash of its endpoint and key, so no secret is stored
 * and an edited indexer starts fresh.
 */
internal fun UsenetIndexer.stateKey(): String = UsenetText.sha256Hex("$endpoint\n$apiKey")

internal fun UsenetProvider.validate() = validateProvider()

internal fun UsenetIndexer.validate() {
    val url = endpointUrl()
    validateIndexer(urlValid = url != null, hasCredentials = !url?.user.isNullOrEmpty() || !url?.password.isNullOrEmpty())
}

internal fun UsenetSourceConfiguration.validate() {
    ranking.validate()
    validateLimits(providers, indexers, addonsAbove?.size ?: 0, maxResults, indexerResultsLimit, UsenetIndexer::validate)
}
