package com.nuvio.app.features.updater

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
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
}
