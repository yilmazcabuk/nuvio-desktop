package com.nuvio.app.features.library.sync

import com.nuvio.app.features.library.LibraryItem

data class LibrarySyncKey(
    val contentId: String,
    val contentType: String,
)

typealias LibraryDeltaEvent = com.nuvio.app.features.library.domain.LibraryDeltaEvent<LibraryItem>
fun LibraryItem.toLibrarySyncKey(): LibrarySyncKey =
    LibrarySyncKey(
        contentId = id,
        contentType = type,
    )
