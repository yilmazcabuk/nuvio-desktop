package com.nuvio.app.features.details

data class MetaExternalRating(
    val source: String,
    val value: Double,
    val isCertified: Boolean = false,
)

data class MetaTrailer(
    val id: String,
    val key: String,
    val name: String,
    val site: String,
    val size: Int? = null,
    val type: String = "Trailer",
    val official: Boolean = false,
    val publishedAt: String? = null,
    val seasonNumber: Int? = null,
    val displayName: String? = null,
    val iso6391: String? = null,
    val url: String? = null,
    val thumbnail: String? = null,
    val fromTmdb: Boolean = false,
)
