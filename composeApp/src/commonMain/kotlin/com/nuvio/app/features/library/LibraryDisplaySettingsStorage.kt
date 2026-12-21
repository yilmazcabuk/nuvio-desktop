package com.nuvio.app.features.library

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object LibraryDisplaySettingsStorage : ProfilePayloadStorage(
    name = "nuvio_library_display_settings",
    mobileKey = "library_display_settings_payload",
)
