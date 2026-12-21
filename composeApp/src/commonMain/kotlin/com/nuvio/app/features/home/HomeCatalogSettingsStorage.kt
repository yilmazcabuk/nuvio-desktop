package com.nuvio.app.features.home

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object HomeCatalogSettingsStorage : ProfilePayloadStorage(
    name = "nuvio_home_catalog_settings",
    mobileKey = "catalog_settings_payload",
    desktopKey = "home_catalog_settings",
)
