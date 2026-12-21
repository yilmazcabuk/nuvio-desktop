package com.nuvio.app.features.player

import android.content.Context

internal actual object PlayerSettingsStorage : PlayerSettingsPreferences(PlayerPreferencePlatform.ANDROID) {
    private var appContext: Context? = null

    fun initialize(context: Context) {
        appContext = context.applicationContext
        store.initialize(context)
    }

    internal fun applicationContext(): Context? = appContext
}
