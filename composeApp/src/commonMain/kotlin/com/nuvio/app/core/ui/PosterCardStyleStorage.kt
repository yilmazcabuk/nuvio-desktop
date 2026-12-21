package com.nuvio.app.core.ui

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object PosterCardStyleStorage : ProfilePayloadStorage(
    name = "nuvio_poster_card_style",
    mobileKey = "poster_card_style_payload",
    desktopKey = "poster_card_style",
)
