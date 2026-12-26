package com.nuvio.app.features.updater

import com.nuvio.app.features.updater.domain.AppUpdate
import com.nuvio.app.features.updater.domain.AppUpdateAssetSelector
import com.nuvio.app.features.updater.domain.ReleaseSelector
import com.nuvio.app.features.updater.domain.UpdateChannel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppUpdaterRepositoryTest {
    @Test
    fun channelsUseTheSameReleaseEndpointsAsTv() {
        assertEquals("releases/latest", AppUpdaterRepository.releasePath(UpdateChannel.STABLE))
        assertEquals("releases?per_page=100", AppUpdaterRepository.releasePath(UpdateChannel.BETA))
        assertEquals("releases?per_page=20", AppUpdaterRepository.releasePath(UpdateChannel.ALL_RELEASES))
    }

    @Test
    fun stableAcceptsReleasesFromAnyBranch() {
        listOf("main", "master", "cmp-rewrite", "1234567").forEach { branch ->
            val response = """{
                "tag_name": "v1.1.0", "target_commitish": "$branch",
                "assets": [{"name": "app.msi", "browser_download_url": "https://example.com/app.msi"}]
            }"""
            assertEquals("v1.1.0", select(response, UpdateChannel.STABLE)?.tag)
        }
    }

    @Test
    fun stableRejectsLegacyBetaNamesEvenIfGithubMarksThemStable() {
        val response = """{
            "tag_name": "1.1.0", "name": "Beta 1.1.0 Hotfix",
            "assets": [{"name": "app.msi", "browser_download_url": "https://example.com/app.msi"}]
        }"""
        assertNull(select(response, UpdateChannel.STABLE))
    }

    @Test
    fun betaSkipsReleasesWithoutAnInstallerAndSortsByVersion() {
        val response = """[
            {"tag_name": "1.1.0-beta.9", "assets": [
                {"name": "app.msi", "browser_download_url": "https://example.com/beta9.msi"}]},
            {"tag_name": "1.2.0", "assets": [
                {"name": "app.zip", "browser_download_url": "https://example.com/app.zip"}]},
            {"tag_name": "1.1.0-beta.10", "assets": [
                {"name": "app.msi", "browser_download_url": "https://example.com/beta10.msi"}]}
        ]"""
        assertEquals("1.1.0-beta.10", select(response, UpdateChannel.BETA)?.tag)
    }

    @Test
    fun betaReceivesFinalPromotion() {
        val response = """[
            {"tag_name": "1.1.0-beta.10", "prerelease": true, "assets": [
                {"name": "app.msi", "browser_download_url": "https://example.com/beta.msi"}]},
            {"tag_name": "1.1.0", "assets": [
                {"name": "app.msi", "browser_download_url": "https://example.com/stable.msi"}]}
        ]"""
        assertEquals("1.1.0", select(response, UpdateChannel.BETA)?.tag)
    }

    @Test
    fun desktopSelectsFirstPublishedReleaseInGithubOrderWithoutChannelOrSemverFiltering() {
        val response = """[
            {"tag_name": "desktop-preview", "name": "Desktop Preview", "prerelease": true, "assets": [
                {"name": "Nuvio.msi", "browser_download_url": "https://example.com/preview.msi"}]},
            {"tag_name": "2.0.0", "assets": [
                {"name": "Nuvio.msi", "browser_download_url": "https://example.com/stable.msi"}]}
        ]"""

        val update = select(
            response = response,
            channel = UpdateChannel.ALL_RELEASES,
            selector = AppUpdateAssetSelector(fileExtensions = listOf(".msi")),
        )

        assertEquals("desktop-preview", update?.tag)
        assertEquals("https://example.com/preview.msi", update?.assetUrl)
    }

    @Test
    fun installerSelectionPreservesArchitecturePreference() {
        val response = """{
            "tag_name": "1.1.0", "assets": [
                {"name": "app-universal.msi", "browser_download_url": "https://example.com/universal.msi"},
                {"name": "app-x64.msi", "browser_download_url": "https://example.com/x64.msi"},
                {"name": "app-arm64.msi", "browser_download_url": "https://example.com/arm64.msi"}
            ]
        }"""
        assertEquals("app-x64.msi", select(response, UpdateChannel.STABLE)?.assetName)
        assertEquals(
            "app-universal.msi",
            select(response, UpdateChannel.STABLE, installerSelector("x86"))?.assetName,
        )
    }

    @Test
    fun adapterPreservesNotesAndInstallerMetadata() {
        val response = """{
            "tag_name": "1.1.0", "name": "Stable", "body": "Notes", "html_url": "https://example.com/release",
            "assets": [{
                "name": "Nuvio.msi", "browser_download_url": "https://example.com/download",
                "content_type": "application/octet-stream", "size": 12345
            }]
        }"""
        assertEquals(
            AppUpdate(
                tag = "1.1.0",
                title = "Stable",
                notes = "Notes",
                releaseUrl = "https://example.com/release",
                assetName = "Nuvio.msi",
                assetUrl = "https://example.com/download",
                assetSizeBytes = 12345L,
            ),
            select(response, UpdateChannel.STABLE),
        )
    }

    private fun installerSelector(architecture: String) = AppUpdateAssetSelector(
        fileExtensions = listOf(".msi", ".exe"),
        preferredNameFragments = listOf(architecture),
        fallbackNameFragments = listOf("universal"),
    )

    private fun select(
        response: String,
        channel: UpdateChannel,
        selector: AppUpdateAssetSelector = installerSelector("x64"),
    ): AppUpdate? =
        ReleaseSelector.selectUpdate(AppUpdaterRepository.decodeReleases(response, channel), channel, selector)
}
