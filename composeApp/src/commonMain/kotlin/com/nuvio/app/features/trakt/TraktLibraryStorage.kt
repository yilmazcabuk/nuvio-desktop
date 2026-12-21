package com.nuvio.app.features.trakt

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object TraktLibraryStorage : ProfilePayloadStorage(
    name = "nuvio_trakt_library",
    mobileKey = "trakt_library_payload",
    desktopKey = "trakt_library",
)
