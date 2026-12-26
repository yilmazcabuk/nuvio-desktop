package com.nuvio.app.features.search

import com.nuvio.app.core.storage.ProfilePayloadStorage

internal object SearchHistoryStorage : ProfilePayloadStorage(
    name = "nuvio_search_history",
    payloadKey = "search_history",
) {
    private const val enabledKey = "recent_searches_enabled"

    fun loadEnabled(): Boolean? = loadBoolean(enabledKey)
    fun saveEnabled(enabled: Boolean) = saveBoolean(enabledKey, enabled)
}
