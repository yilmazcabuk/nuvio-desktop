package com.nuvio.app.features.usenet

import android.content.Context

internal actual val platformUsenetOperations: UsenetOperations get() = AndroidUsenetPlatform

/** Android runs the engine as a child process, launched from the APK's native library directory. */
internal object AndroidUsenetPlatform : JvmUsenetPlatform() {
    private lateinit var appContext: Context
    private val sourceStorage by lazy { UsenetSourceStorage(appContext) }
    private val engineStorage by lazy { UsenetEngineSettingsStorage(appContext) }
    override val indexerStateStorage by lazy { SharedPreferencesNewznabStateStorage(appContext) }
    override val unplayableStorage by lazy { SharedPreferencesUnplayableReleaseStorage(appContext) }
    override val statsStorage by lazy { SharedPreferencesUsenetStatsStorage(appContext) }
    override fun createHost(): UsenetEngineHost = AndroidUsenetEngineHost(appContext)
    override val unavailableReason = "Usenet is not initialized"

    fun initialize(context: Context) {
        appContext = context.applicationContext
        UsenetStartupReports.initialize(SharedUsenetPreferences(appContext, UsenetStartupReports.PREFERENCES))
    }

    override val ready: Boolean get() = ::appContext.isInitialized

    override val isSupported: Boolean = true

    // The statistics learn the providers' server URLs, so engine reports, which name servers by URL, count for them.
    override fun loadSources(profileId: Int): UsenetSourceConfiguration =
        sourceStorage.read(profileId).also { sourceStats.knowProviders(it.providers) }

    override fun saveSources(profileId: Int, value: UsenetSourceConfiguration) {
        sourceStorage.update(profileId, value)
        sourceStats.knowProviders(value.providers)
    }

    override fun removeProfile(profileId: Int) = sourceStorage.removeProfile(profileId)

    override fun clearAll() {
        if (!ready) return
        sourceStorage.clear()
        indexerStateStorage.clear()
        unplayableStorage.clear()
        UsenetStartupReports.clear()
        statsStorage.clearAll()
    }

    override fun loadEngineSettings(): UsenetConfiguration = if (ready) engineStorage.read() else UsenetConfiguration()

    override fun saveEngineSettings(value: UsenetConfiguration) {
        engineStorage.update(value)
        sidecar.settingsChanged()
    }
}
