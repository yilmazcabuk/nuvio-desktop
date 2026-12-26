package com.nuvio.app.features.updater

import com.nuvio.app.features.updater.domain.AppUpdateAssetCandidate
import com.nuvio.app.features.updater.domain.selectBestUpdateAsset
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class AppUpdaterPlatformDesktopTest {
    @Test
    fun windowsInstallerCommandUsesMsiexecForMsiOnly() {
        val msi = File("Nuvio.msi")
        val exe = File("Nuvio.exe")

        assertEquals(listOf("msiexec", "/i", msi.absolutePath), windowsInstallerCommand(msi))
        assertEquals(listOf(exe.absolutePath), windowsInstallerCommand(exe))
    }

    @Test
    fun updaterSelectsOnlyWindowsInstallersFromMixedReleases() {
        fun asset(name: String) = AppUpdateAssetCandidate(name, "https://example.org/$name")
        val otherAssets = listOf(asset("Nuvio.dmg"), asset("Nuvio.deb"), asset("Nuvio.apk"))
        val selector = AppUpdaterPlatform.assetSelector
        assertNull(selectBestUpdateAsset(otherAssets, selector))
        for (name in listOf("Nuvio-Windows-x64.msi", "Nuvio-Windows-x64.exe")) {
            val installer = asset(name)
            assertEquals(installer, selectBestUpdateAsset(otherAssets + installer, selector))
        }
    }

    @Test
    fun checksumManifestUrlReplacesAssetNameInSameReleaseDirectory() {
        assertEquals(
            "https://github.com/NuvioMedia/NuvioDesktop/releases/download/v1.2.3/SHA256SUMS.txt",
            checksumManifestUrl(
                "https://github.com/NuvioMedia/NuvioDesktop/releases/download/v1.2.3/Nuvio-Windows-x64-1.2.3.msi?foo=bar",
            ),
        )
        assertNull(checksumManifestUrl("not a url"))
    }

    @Test
    fun parseExpectedSha256MatchesExactAssetNameInTextAndBinaryFormats() {
        val hashA = "a".repeat(64)
        val hashB = "B".repeat(64)
        val manifest = """
            # release checksums
            $hashA  Nuvio-Windows-x64-1.2.3.msi
            $hashB *release/Nuvio-Windows-arm64-1.2.3.msi
        """.trimIndent()

        assertEquals(hashA, parseExpectedSha256(manifest, "Nuvio-Windows-x64-1.2.3.msi"))
        assertEquals(hashB.lowercase(), parseExpectedSha256(manifest, "Nuvio-Windows-arm64-1.2.3.msi"))
        assertNull(parseExpectedSha256(manifest, "Nuvio-Windows-x86-1.2.3.msi"))
    }

    @Test
    fun computeFileSha256MatchesKnownDigest() {
        val tempFile = File.createTempFile("nuvio-updater-sha256-", ".bin")
        try {
            tempFile.writeText("nuvio")
            assertEquals(
                "83f41b253eebe749bd32512d0985d2562207126cf1c10b1f8dabac552ed7f061",
                computeFileSha256(tempFile),
            )
        } finally {
            tempFile.delete()
        }
    }

    @Test
    fun verifyDownloadedChecksumFailsClosedWhenManifestMissingOrUnmatched() {
        val tempFile = File.createTempFile("nuvio-updater-verify-", ".msi")
        val assetUrl = "https://github.com/NuvioMedia/NuvioDesktop/releases/download/v1.2.3/Nuvio.msi"
        val validSha = "83f41b253eebe749bd32512d0985d2562207126cf1c10b1f8dabac552ed7f061"
        try {
            tempFile.writeText("nuvio")

            // Matching manifest succeeds.
            verifyDownloadedChecksum(
                assetUrl = assetUrl,
                assetName = "Nuvio.msi",
                file = tempFile,
                fetchManifest = { "$validSha  Nuvio.msi\n" },
            )

            // Unavailable manifest fails closed.
            assertFailsWith<IllegalStateException> {
                verifyDownloadedChecksum(
                    assetUrl = assetUrl,
                    assetName = "Nuvio.msi",
                    file = tempFile,
                    fetchManifest = { null },
                )
            }

            // Missing asset entry fails closed.
            assertFailsWith<IllegalStateException> {
                verifyDownloadedChecksum(
                    assetUrl = assetUrl,
                    assetName = "Nuvio.msi",
                    file = tempFile,
                    fetchManifest = { "$validSha  OtherAsset.msi\n" },
                )
            }

            // Mismatched digest fails closed.
            assertFailsWith<IllegalStateException> {
                verifyDownloadedChecksum(
                    assetUrl = assetUrl,
                    assetName = "Nuvio.msi",
                    file = tempFile,
                    fetchManifest = { "${"0".repeat(64)}  Nuvio.msi\n" },
                )
            }
        } finally {
            tempFile.delete()
        }
    }
}
