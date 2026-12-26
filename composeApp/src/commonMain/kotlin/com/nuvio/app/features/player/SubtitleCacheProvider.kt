package com.nuvio.app.features.player

expect object SubtitleCacheProvider {
    /**
     * Caches subtitle files locally and returns updated [SubtitleInput] list
     * with local URIs instead of remote HTTP URLs.
     *
     * Returns null if caching fails or no subtitles could be downloaded.
     */
    suspend fun cacheForExternalPlayer(subtitles: List<SubtitleInput>): List<SubtitleInput>?
}
