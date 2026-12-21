package com.nuvio.app.features.updater

import com.nuvio.app.features.updater.application.UpdateInstaller
import com.nuvio.app.features.updater.domain.AppUpdateAssetSelector

data class AppUpdateReleaseSource(
    val owner: String,
    val repo: String,
    val channelBranch: String? = null,
    val includePrereleases: Boolean = false,
    val userAgent: String,
)

internal fun apkAssetSelector(supportedAbis: List<String>) = AppUpdateAssetSelector(
    fileExtensions = listOf(".apk"),
    contentTypes = listOf("application/vnd.android.package-archive"),
    preferredNameFragments = supportedAbis,
    fallbackNameFragments = listOf("universal", "all"),
)

expect object AppUpdaterPlatform : UpdateInstaller {
    val isSupported: Boolean
    val isDebugBuild: Boolean
    val hasSingleUpdateChannel: Boolean

    val releaseSource: AppUpdateReleaseSource

    val assetSelector: AppUpdateAssetSelector

    val currentVersionName: String

    fun getIgnoredTag(): String?

    fun setIgnoredTag(tag: String?)

    fun getUpdateChannel(): String?

    fun setUpdateChannel(channel: String)

    override fun deleteDownloadedUpdate(path: String)

    override suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ): Result<String>

    override fun canInstallDownloadedUpdate(): Boolean

    fun openInstallPermissionSettings()

    override fun installDownloadedUpdate(path: String): Result<Unit>
}
