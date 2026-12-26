package com.nuvio.app.features.details

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object MetaScreenSettingsStorage : ProfilePayloadStorage(
    name = "nuvio_meta_screen_settings",
    payloadKey = "meta_screen_settings",
)
