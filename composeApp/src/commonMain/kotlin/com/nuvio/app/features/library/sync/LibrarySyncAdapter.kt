package com.nuvio.app.features.library.sync

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.application.LibrarySyncPort
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class LibrarySyncKey(
    @SerialName("content_id") val contentId: String,
    @SerialName("content_type") val contentType: String,
)

typealias LibraryDeltaEvent = com.nuvio.app.features.library.domain.LibraryDeltaEvent<LibraryItem>
typealias LibrarySyncAdapter = LibrarySyncPort<LibraryItem, LibrarySyncKey>

fun LibraryItem.toLibrarySyncKey(): LibrarySyncKey =
    LibrarySyncKey(
        contentId = id,
        contentType = type,
    )
