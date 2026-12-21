package com.nuvio.app.features.p2p

import com.nuvio.app.core.storage.ProfilePreferences

internal object P2pSettingsStorage : ProfilePreferences("torrent_settings") {
    private const val p2pEnabledKey = "p2p_enabled"
    private const val enableUploadKey = "enable_upload"
    private const val hideTorrentStatsKey = "hide_torrent_stats"
    private const val torrentProfileKey = "torrent_profile"
    private const val cacheSizeKey = "cache_size"

    fun loadP2pEnabled(): Boolean? = loadBoolean(p2pEnabledKey)
    fun saveP2pEnabled(enabled: Boolean) = saveBoolean(p2pEnabledKey, enabled)
    fun loadEnableUpload(): Boolean? = loadBoolean(enableUploadKey)
    fun saveEnableUpload(enabled: Boolean) = saveBoolean(enableUploadKey, enabled)
    fun loadHideTorrentStats(): Boolean? = loadBoolean(hideTorrentStatsKey)
    fun saveHideTorrentStats(enabled: Boolean) = saveBoolean(hideTorrentStatsKey, enabled)
    fun loadTorrentProfile(): String? = loadString(torrentProfileKey)
    fun saveTorrentProfile(profile: String) = saveString(torrentProfileKey, profile)
    fun loadCacheSize(): String? = loadString(cacheSizeKey)
    fun saveCacheSize(size: String) = saveString(cacheSizeKey, size)
}
