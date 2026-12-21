package com.nuvio.app.features.details

data class DetailBackdropRequest(val id: String, val type: String, val language: String)

fun detailBackdropRequest(
    id: String,
    type: String,
    language: String,
    landscape: Boolean,
    artworkEnabled: Boolean,
): DetailBackdropRequest? {
    if (!landscape || (!artworkEnabled && !id.startsWith("tmdb:"))) return null
    return DetailBackdropRequest(id, type, language)
}
