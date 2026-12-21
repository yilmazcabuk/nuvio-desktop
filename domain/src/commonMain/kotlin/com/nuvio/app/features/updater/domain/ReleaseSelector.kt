package com.nuvio.app.features.updater.domain

object ReleaseSelector {
    private val prereleaseNamePattern = Regex(
        "(?:^|[\\s._-])(alpha|beta|rc|preview)(?:[\\s._-]|$)",
        RegexOption.IGNORE_CASE
    )

    fun selectUpdate(
        releases: List<UpdateRelease>,
        channel: UpdateChannel,
        selector: AppUpdateAssetSelector,
    ): AppUpdate? {
        val eligible = eligibleReleases(releases, channel)
        // The desktop channel only considers the first published release, even if
        // that release has no compatible installer.
        val candidates = if (channel == UpdateChannel.ALL_RELEASES) eligible.take(1) else eligible
        return candidates.firstNotNullOfOrNull { release ->
            val asset = selectBestUpdateAsset(release.assets, selector) ?: return@firstNotNullOfOrNull null
            val tag = if (channel == UpdateChannel.ALL_RELEASES) {
                release.tagName?.takeIf(String::isNotBlank)
                    ?: release.name?.takeIf(String::isNotBlank)
                    ?: return@firstNotNullOfOrNull null
            } else {
                release.tagName?.takeIf { VersionUtils.parse(it) != null } ?: release.name.orEmpty()
            }
            AppUpdate(
                tag = tag,
                title = release.name?.takeIf(String::isNotBlank) ?: tag,
                notes = release.notes,
                releaseUrl = release.releaseUrl,
                assetName = asset.name,
                assetUrl = asset.downloadUrl,
                assetSizeBytes = asset.size,
            )
        }
    }

    fun eligibleReleases(
        releases: List<UpdateRelease>,
        channel: UpdateChannel
    ): List<UpdateRelease> {
        if (channel == UpdateChannel.ALL_RELEASES) {
            return releases.filterNot(UpdateRelease::draft)
        }

        return releases
            .asSequence()
            .filterNot(UpdateRelease::draft)
            .mapNotNull { release ->
                val version = releaseVersion(release) ?: return@mapNotNull null
                ReleaseCandidate(
                    release = release,
                    version = version,
                    prerelease = isPrerelease(release, version)
                )
            }
            .filter { candidate -> channel == UpdateChannel.BETA || !candidate.prerelease }
            .sortedByDescending(ReleaseCandidate::version)
            .map(ReleaseCandidate::release)
            .toList()
    }

    private fun releaseVersion(release: UpdateRelease): SemanticVersion? =
        VersionUtils.parse(release.tagName) ?: VersionUtils.parse(release.name)

    private fun isPrerelease(
        release: UpdateRelease,
        version: SemanticVersion
    ): Boolean = release.prerelease ||
        version.prerelease.isNotEmpty() ||
        prereleaseNamePattern.containsMatchIn(release.name.orEmpty())

    private data class ReleaseCandidate(
        val release: UpdateRelease,
        val version: SemanticVersion,
        val prerelease: Boolean
    )
}
