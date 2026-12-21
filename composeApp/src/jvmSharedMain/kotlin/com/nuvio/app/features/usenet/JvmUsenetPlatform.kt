package com.nuvio.app.features.usenet

/** Only JVM clients can use raw NNTP sessions. */
internal abstract class JvmUsenetPlatform : EngineUsenetPlatform() {
    private val tester by lazy { NntpProviderTester() }
    private val tuner by lazy { NntpProviderTuner(tester) }

    override val providerToolsSupported: Boolean = true

    override suspend fun testProvider(provider: UsenetProvider, allowPrivateNetwork: Boolean): UsenetProviderTestResult {
        if (runCatching { provider.validate() }.isFailure) return UsenetProviderTestResult.INVALID
        return tester.test(provider, allowPrivateNetwork)
    }

    override suspend fun tuneProvider(
        provider: UsenetProvider,
        allowPrivateNetwork: Boolean,
        pipeline: Int,
        onProgress: (TuneProgress) -> Unit,
    ): TuneOutcome {
        if (runCatching { provider.validate() }.isFailure) return TuneOutcome.Failed(TuneFailure.CONNECT, UsenetProviderTestResult.INVALID)
        return tuner.tune(provider, allowPrivateNetwork, pipeline, onProgress)
    }

    override fun dateTime(epochMs: Long): String =
        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.MEDIUM).format(java.util.Date(epochMs))

    override fun clockTime(epochMs: Long): String =
        java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(epochMs))
}
