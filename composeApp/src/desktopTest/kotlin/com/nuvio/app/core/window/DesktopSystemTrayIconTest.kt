package com.nuvio.app.core.window

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopSystemTrayIconTest {
    @Test
    fun `window closes to tray only when enabled and icon is installed`() {
        assertTrue(shouldHideWindowToTray(closeToTrayEnabled = true, trayIconInstalled = true))
        assertFalse(shouldHideWindowToTray(closeToTrayEnabled = false, trayIconInstalled = true))
        assertFalse(shouldHideWindowToTray(closeToTrayEnabled = true, trayIconInstalled = false))
    }

    @Test
    fun `tray tooltip and status reflect active playback state`() {
        assertEquals("Nuvio", formatTrayTooltip(null))
        assertEquals("Not playing", formatTrayStatusLabel(null))

        val playing = TrayPlaybackState(title = "Dune: Part Two", isPlaying = true)
        assertEquals("Nuvio — Playing: Dune: Part Two", formatTrayTooltip(playing))
        assertEquals("Playing: Dune: Part Two", formatTrayStatusLabel(playing))

        val paused = TrayPlaybackState(title = "Severance S02E01", isPlaying = false)
        assertEquals("Nuvio — Paused: Severance S02E01", formatTrayTooltip(paused))
        assertEquals("Paused: Severance S02E01", formatTrayStatusLabel(paused))
    }
}
