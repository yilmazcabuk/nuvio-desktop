package com.nuvio.app.features.player

import android.content.Context

internal actual object PlayerTrackPreferenceStorage : PlayerTrackPreferences(PlayerPreferencePlatform.ANDROID) {
    fun initialize(context: Context) = store.initialize(context)

    // Keep a track's fields in a single SharedPreferences edit, including removals.
    override fun writeTrack(fields: Map<String, String?>, booleans: Map<String, Boolean?>) {
        store.preferences?.edit()?.apply {
            fields.forEach { (key, value) -> putString(key, value) }
            booleans.forEach { (key, value) ->
                if (value == null) remove(key) else putBoolean(key, value)
            }
        }?.apply()
    }
}
