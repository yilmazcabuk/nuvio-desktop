package com.nuvio.app.features.updater

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppUpdaterPlatformDesktopTest {
    @Test
    fun windowsInstallerCommandUsesMsiexecForMsiOnly() {
        val msi = File("/tmp/Nuvio.msi")
        val exe = File("/tmp/Nuvio.exe")

        assertEquals(listOf("msiexec", "/i", msi.absolutePath), windowsInstallerCommand(msi))
        assertEquals(listOf(exe.absolutePath), windowsInstallerCommand(exe))
    }

    @Test
    fun linuxUpdateFileExtensionsMatchInstallMethod() {
        assertEquals(listOf(".AppImage"), linuxUpdateFileExtensions(LinuxInstallMethod.APP_IMAGE))
        assertEquals(listOf(".rpm"), linuxUpdateFileExtensions(LinuxInstallMethod.RPM))
        assertEquals(listOf(".deb"), linuxUpdateFileExtensions(LinuxInstallMethod.DEB))
        assertEquals(emptyList(), linuxUpdateFileExtensions(LinuxInstallMethod.FLATPAK))
        assertEquals(listOf(".deb", ".AppImage"), linuxUpdateFileExtensions(LinuxInstallMethod.UNKNOWN))
    }

    @Test
    fun resolveLinuxInstallMethodPrioritizesAppImageThenFlatpakThenPackageManagers() {
        assertEquals(
            LinuxInstallMethod.APP_IMAGE,
            resolveLinuxInstallMethod(
                appImagePath = "/opt/Nuvio.AppImage",
                appImageExists = true,
                flatpakId = "com.nuvio.media.desktop",
                flatpakInfoExists = true,
                launcherPath = "/usr/bin/nuvio",
                isOwnedByRpm = { true },
                isOwnedByDpkg = { true },
            ),
        )
        assertEquals(
            LinuxInstallMethod.FLATPAK,
            resolveLinuxInstallMethod(
                appImagePath = "/opt/missing.AppImage",
                appImageExists = false,
                flatpakId = null,
                flatpakInfoExists = true,
                launcherPath = "/usr/bin/nuvio",
                isOwnedByRpm = { true },
                isOwnedByDpkg = { true },
            ),
        )
        assertEquals(
            LinuxInstallMethod.RPM,
            resolveLinuxInstallMethod(
                appImagePath = null,
                appImageExists = false,
                flatpakId = null,
                flatpakInfoExists = false,
                launcherPath = "/usr/bin/nuvio",
                isOwnedByRpm = { true },
                isOwnedByDpkg = { true },
            ),
        )
        assertEquals(
            LinuxInstallMethod.DEB,
            resolveLinuxInstallMethod(
                appImagePath = null,
                appImageExists = false,
                flatpakId = null,
                flatpakInfoExists = false,
                launcherPath = "/usr/bin/nuvio",
                isOwnedByRpm = { false },
                isOwnedByDpkg = { true },
            ),
        )
        assertEquals(
            LinuxInstallMethod.UNKNOWN,
            resolveLinuxInstallMethod(
                appImagePath = null,
                appImageExists = false,
                flatpakId = null,
                flatpakInfoExists = false,
                launcherPath = null,
                isOwnedByRpm = { true },
                isOwnedByDpkg = { true },
            ),
        )
    }

    @Test
    fun linuxLauncherPathIgnoresBareJavaProcessWithoutJpackageProperty() {
        assertEquals(
            "/opt/nuvio/bin/Nuvio",
            linuxLauncherPathFrom(jpackageAppPath = "/opt/nuvio/bin/Nuvio", processCommand = "/usr/bin/java"),
        )
        assertEquals(
            "/usr/bin/nuvio",
            linuxLauncherPathFrom(jpackageAppPath = null, processCommand = "/usr/bin/nuvio"),
        )
        assertNull(
            linuxLauncherPathFrom(jpackageAppPath = "  ", processCommand = "/usr/lib/jvm/java-25/bin/java"),
        )
    }

    @Test
    fun appImageReplaceScriptQuotesPathsAndWaitsForCurrentPid() {
        val script = appImageReplaceScript(
            downloadedPath = "/tmp/it's new.AppImage",
            appImagePath = "/home/user/Nuvio's.AppImage",
            currentPid = 4242L,
        )

        assertTrue(script.contains("kill -0 4242"))
        assertTrue(script.contains("'/tmp/it'\\''s new.AppImage'"))
        assertTrue(script.contains("'/home/user/Nuvio'\\''s.AppImage'"))
        assertTrue(script.contains("xdg-open '/tmp/it'\\''s new.AppImage'"))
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
            $hashB *release/Nuvio-Linux-x86_64-1.2.3.AppImage
        """.trimIndent()

        assertEquals(hashA, parseExpectedSha256(manifest, "Nuvio-Windows-x64-1.2.3.msi"))
        assertEquals(hashB.lowercase(), parseExpectedSha256(manifest, "Nuvio-Linux-x86_64-1.2.3.AppImage"))
        assertNull(parseExpectedSha256(manifest, "Nuvio-macOS-arm64-1.2.3.dmg"))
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
