package com.nuvio.app.features.autosync

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import com.nuvio.app.features.audiosync.AudioSyncFallback
import com.nuvio.app.features.audiosync.MpvAudioSyncHost
import com.nuvio.app.features.streams.StreamSubtitle
import kotlinx.coroutines.CoroutineScope

/**
 * Creates the AutoSync coordinator for one libmpv source and disposes it with that source.
 * Pass the libmpv controller through [AutoSyncMpvCoordinator.wrap] before `onControllerReady`.
 */
@Composable
internal fun rememberLibmpvAutoSyncCoordinator(
    scope: CoroutineScope,
    sourceUrl: String,
    sourceHeaders: Map<String, String>,
    externalSubtitles: List<StreamSubtitle>,
    preferredSubtitleLanguage: String?,
    getMpvHost: () -> MpvAudioSyncHost?,
    onSubtitleDelayChanged: (Int) -> Unit,
): AutoSyncMpvCoordinator {
    val context = LocalContext.current
    val latestExternalSubtitles = rememberUpdatedState(externalSubtitles)
    val latestPreferredLanguage = rememberUpdatedState(preferredSubtitleLanguage)
    val latestGetMpvHost = rememberUpdatedState(getMpvHost)
    val latestOnSubtitleDelayChanged = rememberUpdatedState(onSubtitleDelayChanged)
    val coordinator = remember(sourceUrl, sourceHeaders, scope) {
        val subtitleHeaders: (String) -> Map<String, String> = { subtitleUrl ->
            latestExternalSubtitles.value
                .firstOrNull { it.url == subtitleUrl }
                ?.headers
                .orEmpty()
        }
        AutoSyncMpvCoordinator(
            scope = scope,
            sourceUrl = sourceUrl,
            sourceHeaders = sourceHeaders,
            getSubtitleHeaders = subtitleHeaders,
            getPreferredLanguage = { latestPreferredLanguage.value },
            platform = AndroidAutoSyncMpvPlatform(context.applicationContext),
            audioFallbackFactory = {
                latestGetMpvHost.value()?.let { host ->
                    AudioSyncFallback.forMpv(
                        context = context.applicationContext,
                        scope = scope,
                        mpvHost = host,
                        sourceUrl = sourceUrl,
                        sourceHeaders = sourceHeaders,
                        getSubtitleHeaders = subtitleHeaders,
                        onSubtitleDelayChanged = { delayMs -> latestOnSubtitleDelayChanged.value(delayMs) },
                    )
                }
            },
        )
    }
    DisposableEffect(coordinator) {
        onDispose { coordinator.dispose() }
    }
    return coordinator
}
