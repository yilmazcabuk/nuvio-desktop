package com.nuvio.app.features.trakt

data class TraktPublicListImportMetadata(
    val title: String? = null,
    val coverImageUrl: String? = null,
    val traktListId: Long? = null,
)

data class TraktPublicListSearchResult(
    val traktListId: Long,
    val title: String,
    val subtitle: String,
    val coverImageUrl: String? = null,
    val sortBy: String? = null,
    val sortHow: String? = null,
)
