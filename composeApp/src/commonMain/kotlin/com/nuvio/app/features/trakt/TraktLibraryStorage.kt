package com.nuvio.app.features.trakt

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object TraktLibraryStorage : ProfilePayloadStorage(
    name = "nuvio_trakt_library",
    payloadKey = "trakt_library",
)
