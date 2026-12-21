package com.nuvio.app.features.membership

data class ProfileBackgroundCatalogItem(
    val id: String,
    val displayName: String,
    val landscapeImageBytes: ByteArray? = null,
    val portraitImageBytes: ByteArray? = null,
    val assetVersion: Int,
    val publicImageUrl: String? = null,
)

data class BackgroundAsset(
    val id: String,
    val displayName: String,
    val storagePath: String,
    val portraitStoragePath: String?,
    val assetVersion: Int,
)
