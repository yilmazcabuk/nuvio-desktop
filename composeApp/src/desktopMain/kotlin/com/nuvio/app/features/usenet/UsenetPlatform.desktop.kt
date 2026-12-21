package com.nuvio.app.features.usenet

import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.HttpTimeout

/** The desktop runs the engine as a child process, as Android does; see [DesktopUsenetEngineBinary]. */
internal actual val platformUsenetOperations: UsenetOperations = object : JvmUsenetPlatform() {
    private val sourceStorage by lazy { DesktopUsenetSourceStorage() }
    private val engineStorage by lazy { DesktopUsenetEngineSettingsStorage() }
    override val indexerStateStorage by lazy { DesktopNewznabStateStorage() }
    override val unplayableStorage by lazy { DesktopUnplayableReleaseStorage() }
    override val statsStorage by lazy { DesktopUsenetStatsStorage() }
    override fun createHost(): UsenetEngineHost = DesktopUsenetEngineHost()
    override val unavailableReason = "Usenet is not available on this computer"

    // Nothing to wait for on the desktop: its storage needs no app context, unlike Android's.
    override val ready: Boolean get() = isSupported

    init {
        if (DesktopUsenetEngineBinary.isAvailable) {
            UsenetStartupReports.initialize(DesktopUsenetPreferences(UsenetStartupReports.PREFERENCES))
        }
    }

    override val isSupported: Boolean get() = DesktopUsenetEngineBinary.isAvailable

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

internal actual fun createUsenetHttpClient(socketTimeoutMillis: Long, requestTimeoutMillis: Long): HttpClient =
    HttpClient(CIO) {
        expectSuccess = false
        install(HttpTimeout) {
            connectTimeoutMillis = 10_000
            this.socketTimeoutMillis = socketTimeoutMillis
            this.requestTimeoutMillis = requestTimeoutMillis
        }
    }
