package com.nuvio.app.core.window

import co.touchlab.kermit.Logger
import java.awt.AWTException
import java.awt.EventQueue
import java.awt.Image
import java.awt.MenuItem
import java.awt.PopupMenu
import java.awt.SystemTray
import java.awt.TrayIcon

internal data class TrayPlaybackState(
    val title: String,
    val isPlaying: Boolean,
)

internal class DesktopSystemTrayIcon(
    private val image: Image,
    private val openLabel: String,
    private val quitLabel: String,
) {
    private val log = Logger.withTag("DesktopSystemTray")
    private var trayIcon: TrayIcon? = null
    private var statusItem: MenuItem? = null
    private var togglePlaybackItem: MenuItem? = null
    private var playbackHandler: (() -> Unit)? = null

    val isInstalled: Boolean
        get() = trayIcon != null

    fun install(
        onOpen: () -> Unit,
        onQuit: () -> Unit,
        onTogglePlayback: (() -> Unit)? = null,
    ): Boolean {
        if (!SystemTray.isSupported()) return false

        playbackHandler = onTogglePlayback
        val status = MenuItem("").apply { isEnabled = false }
        val toggle = MenuItem("Play / Pause").apply {
            isEnabled = false
            addActionListener { playbackHandler?.invoke() }
        }
        val popupMenu = PopupMenu().apply {
            add(status)
            add(toggle)
            addSeparator()
            add(MenuItem(openLabel).apply { addActionListener { onOpen() } })
            addSeparator()
            add(MenuItem(quitLabel).apply { addActionListener { onQuit() } })
        }
        val icon = TrayIcon(image, "Nuvio", popupMenu).apply {
            isImageAutoSize = true
            addActionListener { onOpen() }
        }

        return try {
            SystemTray.getSystemTray().add(icon)
            trayIcon = icon
            statusItem = status
            togglePlaybackItem = toggle
            updatePlaybackState(null)
            true
        } catch (error: AWTException) {
            log.e(error) { "Failed to install system tray icon" }
            false
        }
    }

    fun updatePlaybackState(state: TrayPlaybackState?) {
        val icon = trayIcon ?: return
        val status = statusItem ?: return
        val toggle = togglePlaybackItem ?: return
        val apply = {
            icon.toolTip = formatTrayTooltip(state)
            status.label = formatTrayStatusLabel(state)
            toggle.label = if (state?.isPlaying == true) "Pause" else "Play"
            toggle.isEnabled = state != null && playbackHandler != null
        }
        if (EventQueue.isDispatchThread()) {
            apply()
        } else {
            EventQueue.invokeLater(apply)
        }
    }

    fun remove() {
        val icon = trayIcon ?: return
        SystemTray.getSystemTray().remove(icon)
        trayIcon = null
        statusItem = null
        togglePlaybackItem = null
        playbackHandler = null
    }
}

internal fun shouldHideWindowToTray(
    closeToTrayEnabled: Boolean,
    trayIconInstalled: Boolean,
): Boolean = closeToTrayEnabled && trayIconInstalled

internal fun formatTrayTooltip(state: TrayPlaybackState?): String {
    if (state == null || state.title.isBlank()) return "Nuvio"
    val prefix = if (state.isPlaying) "Playing" else "Paused"
    return "Nuvio — $prefix: ${state.title.trim()}"
}

internal fun formatTrayStatusLabel(state: TrayPlaybackState?): String {
    if (state == null || state.title.isBlank()) return "Not playing"
    val prefix = if (state.isPlaying) "Playing" else "Paused"
    val cleanTitle = state.title.trim().let { if (it.length > 40) it.take(39) + "…" else it }
    return "$prefix: $cleanTitle"
}
