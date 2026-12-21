package com.nuvio.app.features.updater.domain

enum class UpdateChannel {
    STABLE,
    BETA,
    ALL_RELEASES;

    fun isNewer(tag: String, installedVersion: String): Boolean = when (this) {
        ALL_RELEASES -> VersionUtils.isRemoteNewerLegacy(tag, installedVersion)
        STABLE, BETA -> VersionUtils.isRemoteNewer(tag, installedVersion)
    }

    companion object {
        fun defaultForVersion(versionName: String): UpdateChannel =
            if (VersionUtils.isPrerelease(versionName)) BETA else STABLE
    }
}
