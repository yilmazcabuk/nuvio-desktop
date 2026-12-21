package com.nuvio.app.features.notifications

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object EpisodeReleaseNotificationsStorage : ProfilePayloadStorage(
    name = "nuvio_episode_release_notifications",
    mobileKey = "episode_release_notifications_payload",
    desktopKey = "episode_release_notifications",
)
