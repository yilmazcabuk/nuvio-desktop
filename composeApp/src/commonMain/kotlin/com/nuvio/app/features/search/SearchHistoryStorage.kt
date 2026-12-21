package com.nuvio.app.features.search

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object SearchHistoryStorage : ProfilePayloadStorage(
    name = "nuvio_search_history",
    mobileKey = "search_history_payload",
    desktopKey = "search_history",
) {
    private const val enabledKey = "recent_searches_enabled"

    fun loadEnabled(): Boolean? = loadBoolean(enabledKey)
    fun saveEnabled(enabled: Boolean) = saveBoolean(enabledKey, enabled)
}
