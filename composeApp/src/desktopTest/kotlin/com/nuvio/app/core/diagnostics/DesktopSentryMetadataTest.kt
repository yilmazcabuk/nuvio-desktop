package com.nuvio.app.core.diagnostics

import kotlin.test.Test
import kotlin.test.assertEquals

class DesktopSentryMetadataTest {
    @Test
    fun createsWindowsX64Metadata() {
        val metadata = desktopSentryMetadata(
            osArchitecture = "amd64",
            versionName = "2.0.0",
            versionCode = 45,
        )

        assertEquals("windows", metadata.platform)
        assertEquals("x86_64", metadata.architecture)
        assertEquals("com.nuvio.media.desktop@2.0.0+45", metadata.release)
        assertEquals("45-windows-x86_64", metadata.distribution)
    }

    @Test
    fun preservesUnknownArchitecture() {
        val metadata = desktopSentryMetadata(
            osArchitecture = "riscv64",
            versionName = "1.0.0",
            versionCode = 1,
        )

        assertEquals("windows", metadata.platform)
        assertEquals("riscv64", metadata.architecture)
    }
}
