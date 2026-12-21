package com.nuvio.app.features.details

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object MetaScreenSettingsStorage : ProfilePayloadStorage(
    name = "nuvio_meta_screen_settings",
    mobileKey = "meta_screen_settings_payload",
    desktopKey = "meta_screen_settings",
)
