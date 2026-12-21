package com.nuvio.app.features.tracking

enum class LibraryListPrivacy { PRIVATE, LINK, FRIENDS, PUBLIC }

data class TrackingListManagementCapabilities(
    val privacyOptions: List<LibraryListPrivacy>,
    val supportsDescription: Boolean = false,
    val supportsReordering: Boolean = false,
)
