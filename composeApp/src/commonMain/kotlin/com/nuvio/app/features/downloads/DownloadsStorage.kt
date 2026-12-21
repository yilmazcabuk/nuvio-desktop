package com.nuvio.app.features.downloads

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object DownloadsStorage : ProfilePayloadStorage(
    name = "nuvio_downloads",
    mobileKey = "downloads_payload",
    desktopKey = "downloads",
)
