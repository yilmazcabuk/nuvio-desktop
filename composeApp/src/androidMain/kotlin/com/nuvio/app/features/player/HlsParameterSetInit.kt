package com.nuvio.app.features.player

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.UriUtil

@OptIn(UnstableApi::class)
internal fun HlsParameterSetInit.withParameterSetInit(
    playlist: String,
    baseUri: String,
    fetchHead: (uri: String) -> ByteArray?,
): String? = prepareHlsPlaylist(playlist) { uri -> fetchHead(UriUtil.resolve(baseUri, uri)) }
