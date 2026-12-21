package com.nuvio.app.features.updater.domain

data class UpdateRelease(
    val tagName: String?,
    val name: String? = null,
    val notes: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val releaseUrl: String? = null,
    val assets: List<AppUpdateAssetCandidate> = emptyList(),
)

data class AppUpdate(
    val tag: String,
    val title: String,
    val notes: String,
    val releaseUrl: String?,
    val assetName: String,
    val assetUrl: String,
    val assetSizeBytes: Long?,
)
