package com.nuvio.app.features.collection

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object CollectionStorage : ProfilePayloadStorage(
    name = "nuvio_collections",
    mobileKey = "collections_payload",
    desktopKey = "collections",
)
