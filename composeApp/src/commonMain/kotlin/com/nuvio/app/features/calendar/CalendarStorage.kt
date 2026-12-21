package com.nuvio.app.features.calendar

import com.nuvio.app.core.storage.PreferenceStorage
import com.nuvio.app.core.storage.ProfileScopedKey

internal object CalendarStorage : PreferenceStorage("nuvio_calendar") {
    private const val payloadKey = "calendar_payload"
    private const val viewModeKey = "calendar_view_mode"

    fun loadPayload(profileId: Int): String? =
        store.getString(ProfileScopedKey.of(payloadKey, profileId))

    fun savePayload(profileId: Int, payload: String) {
        store.putString(ProfileScopedKey.of(payloadKey, profileId), payload)
    }

    fun loadViewMode(): String? =
        store.getString(ProfileScopedKey.of(viewModeKey))

    fun saveViewMode(value: String) {
        store.putString(ProfileScopedKey.of(viewModeKey), value)
    }
}
