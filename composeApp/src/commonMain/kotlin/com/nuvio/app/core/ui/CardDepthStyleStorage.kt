package com.nuvio.app.core.ui

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object CardDepthStyleStorage : ProfilePayloadStorage(
    name = "nuvio_card_depth_style",
    payloadKey = "card_depth_style_payload",
)
