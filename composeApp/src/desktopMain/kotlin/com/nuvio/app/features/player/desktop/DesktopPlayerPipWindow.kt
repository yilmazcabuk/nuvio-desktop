package com.nuvio.app.features.player.desktop

import java.awt.BorderLayout
import java.awt.Color
import java.awt.Dimension
import java.awt.Insets
import java.awt.Panel
import java.awt.Window
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import javax.swing.JDialog

/** Borderless, always-on-top video surface used by desktop PiP. */
internal class DesktopPlayerPipWindow(
    ownerWindow: Window?,
    private val onCloseRequested: () -> Unit,
    private val onFocusGained: () -> Unit = {},
) : JDialog(ownerWindow) {
    /** Heavyweight host required by the native HWND reparenting bridge. */
    val videoHolderPanel = Panel(BorderLayout())

    var aspectRatio: Float = 16f / 9f

    override fun getInsets(): Insets = Insets(0, 0, 0, 0)

    init {
        isUndecorated = true
        isResizable = true
        focusableWindowState = true
        background = Color.BLACK
        minimumSize = Dimension(320, 180)
        rootPane.border = null
        videoHolderPanel.background = Color.BLACK
        contentPane = videoHolderPanel
        title = ""
        addWindowListener(object : WindowAdapter() {
            override fun windowClosing(event: WindowEvent) {
                onCloseRequested()
            }
        })
        addWindowFocusListener(object : WindowAdapter() {
            override fun windowGainedFocus(event: WindowEvent) {
                onFocusGained()
            }
        })
    }

    fun updateWindowTitle(windowTitle: String) {
        title = windowTitle
    }
}
