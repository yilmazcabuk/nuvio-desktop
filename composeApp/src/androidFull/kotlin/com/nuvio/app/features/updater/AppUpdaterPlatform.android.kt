package com.nuvio.app.features.updater

import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.features.updater.application.UpdateInstaller
import com.nuvio.app.features.updater.domain.AppUpdateAssetSelector

actual object AppUpdaterPlatform : UpdateInstaller {
    actual val isSupported: Boolean = true
    actual val isDebugBuild: Boolean
        get() = AndroidAppUpdaterPlatform.isDebugBuild()
    actual val hasSingleUpdateChannel: Boolean = false

    actual val releaseSource: AppUpdateReleaseSource = AppUpdateReleaseSource(
        owner = "NuvioMedia",
        repo = "NuvioMobile",
        channelBranch = "cmp-rewrite",
        userAgent = "NuvioMobile",
    )

    actual val assetSelector: AppUpdateAssetSelector
        get() = apkAssetSelector(AndroidAppUpdaterPlatform.getSupportedAbis())

    actual val currentVersionName: String = AppVersionConfig.VERSION_NAME

    actual fun getIgnoredTag(): String? = AndroidAppUpdaterPlatform.getIgnoredTag()

    actual fun setIgnoredTag(tag: String?) {
        AndroidAppUpdaterPlatform.setIgnoredTag(tag)
    }

    actual fun getUpdateChannel(): String? = AndroidAppUpdaterPlatform.getUpdateChannel()

    actual fun setUpdateChannel(channel: String) {
        AndroidAppUpdaterPlatform.setUpdateChannel(channel)
    }

    actual override fun deleteDownloadedUpdate(path: String) {
        AndroidAppUpdaterPlatform.deleteDownloadedUpdate(path)
    }

    actual override suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ): Result<String> = AndroidAppUpdaterPlatform.downloadUpdateAsset(assetUrl, assetName, onProgress)

    actual override fun canInstallDownloadedUpdate(): Boolean = AndroidAppUpdaterPlatform.canRequestPackageInstalls()

    actual fun openInstallPermissionSettings() {
        AndroidAppUpdaterPlatform.openUnknownSourcesSettings()
    }

    actual override fun installDownloadedUpdate(path: String): Result<Unit> = AndroidAppUpdaterPlatform.installDownloadedUpdate(path)
}
