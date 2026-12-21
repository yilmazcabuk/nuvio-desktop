package com.nuvio.app.features.usenet

import kotlinx.serialization.json.Json
import platform.Foundation.NSDate
import platform.Foundation.NSDateFormatter
import platform.Foundation.NSDateFormatterMediumStyle
import platform.Foundation.NSDateFormatterNoStyle
import platform.Foundation.NSDateFormatterShortStyle
import platform.Foundation.dateWithTimeIntervalSince1970

/**
 * iOS Full links the engine as a library and runs it inside the app (an iOS app cannot start a
 * process). Sources live in the Keychain on this device; search state and statistics in its
 * preferences. The provider test and tuner need raw NNTP sockets and are not offered yet.
 */
internal actual val platformUsenetOperations: UsenetOperations = object : EngineUsenetPlatform() {
    private val sourceStorage by lazy { KeychainUsenetSourceStorage() }
    private val engineStorage by lazy { DefaultsUsenetPreferences("usenet_performance") }
    override val indexerStateStorage by lazy { DefaultsNewznabStateStorage() }
    override val unplayableStorage by lazy { DefaultsUnplayableReleaseStorage() }
    override val statsStorage by lazy { DefaultsUsenetStatsStorage() }
    override fun createHost(): UsenetEngineHost = IosUsenetEngineHost()
    override val unavailableReason = "Usenet is not available on this device"

    override val ready: Boolean = true
    override val prewarmOnLaunch: Boolean get() = UsenetRepository.engineSettings().prewarmOnLaunch
    private val json = Json { ignoreUnknownKeys = true }

    init {
        UsenetStartupReports.initialize(DefaultsUsenetPreferences(UsenetStartupReports.PREFERENCES))
    }

    override val isSupported: Boolean = true

    override val providerToolsSupported: Boolean = false

    // The statistics learn the providers' server URLs, so engine reports, which name servers by URL, count for them.
    override fun loadSources(profileId: Int): UsenetSourceConfiguration =
        sourceStorage.read(profileId).also { sourceStats.knowProviders(it.providers) }

    override fun saveSources(profileId: Int, value: UsenetSourceConfiguration) {
        sourceStorage.update(profileId, value)
        sourceStats.knowProviders(value.providers)
    }

    override fun removeProfile(profileId: Int) = sourceStorage.removeProfile(profileId)

    override fun clearAll() {
        sourceStorage.clear()
        indexerStateStorage.clear()
        unplayableStorage.clear()
        UsenetStartupReports.clear()
        statsStorage.clearAll()
    }

    override fun loadEngineSettings(): UsenetConfiguration = engineStorage.getString(ENGINE_KEY)
        ?.let { runCatching { json.decodeFromString(UsenetConfiguration.serializer(), it) }.getOrNull() }
        ?.sanitized()
        ?: UsenetConfiguration()

    override fun saveEngineSettings(value: UsenetConfiguration) {
        engineStorage.putString(ENGINE_KEY, json.encodeToString(UsenetConfiguration.serializer(), value.sanitized()))
        sidecar.settingsChanged()
    }

    override suspend fun testProvider(provider: UsenetProvider, allowPrivateNetwork: Boolean): UsenetProviderTestResult =
        if (runCatching { provider.validate() }.isFailure) UsenetProviderTestResult.INVALID else UsenetProviderTestResult.UNREACHABLE

    override suspend fun tuneProvider(
        provider: UsenetProvider,
        allowPrivateNetwork: Boolean,
        pipeline: Int,
        onProgress: (TuneProgress) -> Unit,
    ): TuneOutcome = TuneOutcome.Failed(TuneFailure.CONNECT, UsenetProviderTestResult.UNREACHABLE)

    override fun dateTime(epochMs: Long): String = format(epochMs, NSDateFormatterShortStyle, NSDateFormatterMediumStyle)

    override fun clockTime(epochMs: Long): String = format(epochMs, NSDateFormatterNoStyle, NSDateFormatterShortStyle)

    private fun format(epochMs: Long, date: ULong, time: ULong): String = NSDateFormatter().apply {
        dateStyle = date
        timeStyle = time
    }.stringFromDate(NSDate.dateWithTimeIntervalSince1970(epochMs / 1000.0))

    private const val ENGINE_KEY = "configuration"
}
