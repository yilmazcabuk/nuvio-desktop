package com.nuvio.app.features.player

import com.nuvio.app.features.addons.httpGetTextWithHeaders

internal val subtitleCueLoader = LoadSubtitleCues(
    fetch = { url, headers -> httpGetTextWithHeaders(url = url, headers = sanitizePlaybackHeaders(headers)) },
    parse = { body, url -> fixSubtitleSyncCuesForDisplay(PlayerSubtitleCueParser.parse(body, url)) },
)
