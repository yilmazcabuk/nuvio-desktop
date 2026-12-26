package com.nuvio.app.features.player

import com.nuvio.app.features.downloads.DownloadSubtitles
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.player_external_downloading_subtitles
import nuvio.composeapp.generated.resources.player_external_loading_subtitles
import org.jetbrains.compose.resources.getString

suspend fun prepareExternalPlayerLaunch(
    request: ExternalPlayerPlaybackRequest,
    type: String,
    videoId: String,
    forwardSubtitles: Boolean,
    preferredLanguage: String,
    secondaryLanguage: String?,
    subtitleExtras: SubtitleRequestExtras? = null,
    onOverlayMessage: (String?) -> Unit,
): ExternalPlayerPlaybackRequest {
    if (!forwardSubtitles || preferredLanguage.equals(SubtitleLanguageOption.NONE, ignoreCase = true)) {
        return request
    }

    onOverlayMessage(getString(Res.string.player_external_loading_subtitles))

    val downloadedSubtitles = DownloadSubtitles.localSubtitles(request.sourceUrl)
    val subtitles = if (downloadedSubtitles.isNotEmpty()) {
        downloadedSubtitles
            .filter {
                languageMatchesPreference(it.language, preferredLanguage) ||
                    (secondaryLanguage != null && languageMatchesPreference(it.language, secondaryLanguage))
            }
            .map { SubtitleInput(it.url, it.name ?: it.language, it.language) }
            .ifEmpty { null }
    } else {
        SubtitleForwarder.fetchForExternalPlayer(
            type = type,
            videoId = videoId,
            preferredLanguage = preferredLanguage,
            secondaryLanguage = secondaryLanguage,
            extras = subtitleExtras,
        )
    } ?: return request

    onOverlayMessage(getString(Res.string.player_external_downloading_subtitles))
    return request.copy(subtitles = SubtitleCacheProvider.cacheForExternalPlayer(subtitles) ?: subtitles)
}
