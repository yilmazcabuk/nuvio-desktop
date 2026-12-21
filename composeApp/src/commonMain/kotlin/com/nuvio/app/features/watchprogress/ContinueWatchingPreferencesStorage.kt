package com.nuvio.app.features.watchprogress

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object ContinueWatchingPreferencesStorage : ProfilePayloadStorage(
    name = "nuvio_continue_watching_preferences",
    mobileKey = "continue_watching_preferences_payload",
    desktopKey = "continue_watching_preferences",
)
