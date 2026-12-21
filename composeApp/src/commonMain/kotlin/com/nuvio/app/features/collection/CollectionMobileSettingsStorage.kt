package com.nuvio.app.features.collection

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object CollectionMobileSettingsStorage : ProfilePayloadStorage(
    name = "nuvio_collection_mobile_settings",
    mobileKey = "collection_mobile_settings_payload",
    desktopKey = "collection_mobile_settings",
)
