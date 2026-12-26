package com.nuvio.app.features.collection

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object CollectionMobileSettingsStorage : ProfilePayloadStorage(
    name = "nuvio_collection_mobile_settings",
    payloadKey = "collection_mobile_settings",
)
