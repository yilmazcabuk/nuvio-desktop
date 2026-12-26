package com.nuvio.app

import co.touchlab.kermit.Logger
import com.nuvio.app.features.autosync.installAutoSyncPreferences
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import com.nuvio.app.core.window.DesktopSingleInstance
import com.nuvio.app.core.window.DesktopSystemTrayIcon
import com.nuvio.app.core.window.SingleInstanceResult
import com.nuvio.app.core.window.TrayPlaybackState
import com.nuvio.app.core.window.shouldHideWindowToTray
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.core.ui.AppPresenceState
import com.nuvio.app.core.ui.PresenceSnapshot
import com.nuvio.app.features.player.PlayerCommand
import com.nuvio.app.features.player.PlayerControllerBridge
import com.nuvio.app.features.updater.AppUpdaterPlatform
import javax.swing.SwingUtilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource
import org.jetbrains.compose.resources.stringResource
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.WindowPlacement
import androidx.compose.ui.window.WindowPosition
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import androidx.compose.ui.unit.dp
import com.nuvio.app.core.deeplink.handleAppUrl
import com.nuvio.app.core.diagnostics.SentryInitializer
import com.nuvio.app.core.network.DesktopDevelopmentServer
import com.nuvio.app.core.rust.NuvioCoreRustBridge
import com.nuvio.app.core.storage.DesktopJnaBootstrap
import com.nuvio.app.core.ui.NuvioTheme
import com.nuvio.app.core.ui.ProvideWindowsMotion
import com.nuvio.app.core.ui.platformTouchScroll
import com.nuvio.app.features.discordrpc.DiscordPresenceManager
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.p2p.P2pStreamingEngine
import com.nuvio.app.features.player.PlatformPlayerSurface
import com.nuvio.app.features.player.desktop.DesktopAppFullscreenController
import com.nuvio.app.features.player.desktop.DesktopWindowGeometry
import com.nuvio.app.features.player.desktop.DesktopWindowModeStorage
import com.nuvio.app.features.player.desktop.applyNativeDesktopWindowChrome
import com.nuvio.app.features.player.desktop.installDesktopAppFullscreenShortcuts
import com.nuvio.app.features.player.desktop.preloadNativePlayerBridgeAsync
import com.nuvio.app.features.player.desktop.registerDesktopAppFullscreenToggle
import com.nuvio.app.features.player.desktop.trackMaximizedBoundsForCurrentScreen
import com.nuvio.app.features.profiles.ProfileRepository
import com.nuvio.app.features.settings.AppIconRepository
import com.nuvio.app.features.settings.DesktopTraySettings
import com.nuvio.app.features.settings.LocalAppIconPreview
import com.nuvio.app.features.settings.WindowsAppShortcutIconUpdater
import com.nuvio.app.features.settings.applyDesktopRendererPreference
import com.nuvio.app.features.settings.transparentPreviewResource
import com.nuvio.app.features.settings.windowIcons
import com.nuvio.app.features.settings.windowsIconPreview
import java.awt.Desktop
import java.awt.Image
import java.io.IOException
import javax.imageio.ImageIO
import java.awt.Color as AwtColor
import javax.swing.JComponent
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.desktop_tray_open
import nuvio.composeapp.generated.resources.desktop_tray_quit

private val NuvioDesktopNativeBackground = AwtColor(0x0D, 0x0D, 0x0D)
private val log = Logger.withTag("DesktopMain")

internal fun flushDesktopWrites() {
    DesktopWindowModeStorage.flush()
    DownloadsRepository.flushProgress()
}

fun main(args: Array<String>) {
    DesktopDevelopmentServer.connect()
    val smokePlayerUrl = (
        System.getProperty("nuvio.desktop.smokePlayerUrl")
            ?: System.getenv("NUVIO_DESKTOP_SMOKE_PLAYER_URL")
        )
        ?.takeIf { it.isNotBlank() }
    val launchUrls = args.asSequence().map(String::trim).filter(::isDesktopAppUrl).toList()
    val singleInstance: DesktopSingleInstance? = if (smokePlayerUrl == null) {
        when (val result = DesktopSingleInstance.acquireOrForward(DesktopStorage.rootDir, launchUrls)) {
            SingleInstanceResult.ForwardedToExisting -> return
            is SingleInstanceResult.Primary -> result.handle
        }
    } else {
        null
    }
    // Direct platform exits and the updater fallback can bypass the window close handler.
    Runtime.getRuntime().addShutdownHook(Thread(::flushDesktopWrites, "nuvio-flush-writes"))
    applyDesktopRendererPreference()
    SentryInitializer.start()
    DesktopJnaBootstrap.configure()
    installDesktopOpenUriHandler()
    handleDesktopLaunchArgs(args)
    preloadNativePlayerBridgeAsync()
    // Load cached profile data synchronously so the profile color is available
    // on the very first Compose frame.
    ProfileRepository.loadCachedProfiles()
    AppIconRepository.ensureLoaded()
    installAutoSyncPreferences()

    application {
        val appIconState by AppIconRepository.state.collectAsState()
        val closeToTrayEnabled by DesktopTraySettings.closeToTray.collectAsState()
        val trayController = remember { mutableStateOf<DesktopSystemTrayIcon?>(null) }
        val mainWindow = remember { mutableStateOf<ComposeWindow?>(null) }
        val trayOpenLabel = stringResource(Res.string.desktop_tray_open)
        val trayQuitLabel = stringResource(Res.string.desktop_tray_quit)
        val wasFullscreenOnLastExit = remember { DesktopWindowModeStorage.loadWasFullscreen() }
        val wasMaximizedOnLastExit = remember { DesktopWindowModeStorage.loadWasMaximized() }
        val savedGeometry = remember { DesktopWindowModeStorage.loadWindowedGeometry() }
        val windowedPlacement = if (wasMaximizedOnLastExit != false || savedGeometry == null) {
            WindowPlacement.Maximized
        } else {
            WindowPlacement.Floating
        }
        val windowState = rememberWindowState(
            width = savedGeometry?.width?.dp ?: 1280.dp,
            height = savedGeometry?.height?.dp ?: 820.dp,
            position = savedGeometry?.let { WindowPosition.Absolute(x = it.x.dp, y = it.y.dp) }
                ?: WindowPosition.PlatformDefault,
            // Windows fullscreen is emulated natively (see DesktopAppFullscreenController)
            // rather than driven by WindowPlacement, so it's restored separately below.
            placement = windowedPlacement,
        )
        val fullscreenController = remember { DesktopAppFullscreenController() }
        val quitApplication = {
            AppUpdaterPlatform.registerShutdownHandler(null)
            flushDesktopWrites()
            singleInstance?.close()
            P2pStreamingEngine.shutdown()
            DiscordPresenceManager.shutdown()
            SentryInitializer.close()
            exitApplication()
        }
        DisposableEffect(Unit) {
            AppUpdaterPlatform.registerShutdownHandler(quitApplication)
            onDispose { AppUpdaterPlatform.registerShutdownHandler(null) }
        }
        val closeApplication = {
            val window = mainWindow.value
            if (
                window != null &&
                shouldHideWindowToTray(
                    closeToTrayEnabled = closeToTrayEnabled,
                    trayIconInstalled = trayController.value?.isInstalled == true,
                )
            ) {
                window.isVisible = false
            } else {
                quitApplication()
            }
        }

        Window(
            onCloseRequest = closeApplication,
            title = if (smokePlayerUrl == null) "Nuvio" else "Nuvio Player Smoke",
            state = windowState,
            icon = remember(appIconState.selected) { windowsIconPreview(appIconState.selected) }
                ?: painterResource(appIconState.selected.transparentPreviewResource),
        ) {
            SideEffect {
                mainWindow.value = window
                window.background = NuvioDesktopNativeBackground
                window.rootPane.background = NuvioDesktopNativeBackground
                window.contentPane.background = NuvioDesktopNativeBackground
                (window.contentPane as? JComponent)?.isOpaque = true
            }
            LaunchedEffect(Unit) {
                // Neither presence nor version logging is needed to construct the first window.
                withFrameNanos { }
                DiscordPresenceManager.start()
                val version = withContext(Dispatchers.IO) { runCatching { NuvioCoreRustBridge.version() }.getOrNull() }
                if (version != null) {
                    log.i { "Loaded nuvio-core Rust library v$version" }
                } else {
                    log.w { "nuvio-core Rust library unavailable; using Kotlin core fallback" }
                }
            }
            LaunchedEffect(window, appIconState.selected) {
                val images = appIconState.selected.windowIcons()
                if (images.isNotEmpty()) window.iconImages = images
                WindowsAppShortcutIconUpdater.refreshCachedIcon(appIconState.selected)
            }

            LaunchedEffect(window) {
                singleInstance?.setHandlers(
                    onFocus = {
                        SwingUtilities.invokeLater {
                            windowState.isMinimized = false
                            window.isVisible = true
                            window.toFront()
                            window.requestFocus()
                        }
                    },
                    onOpenUrl = { url ->
                        if (isDesktopAppUrl(url)) handleAppUrl(url)
                    },
                )
                applyNativeDesktopWindowChrome(window)
                installWindowsTouchScroll()
                // Windows fullscreen is emulated natively and isn't reflected by
                // WindowPlacement, so it must be re-applied once the window peer exists.
                fullscreenController.applyRestoredFullscreenState(window, windowState, wasFullscreenOnLastExit)
            }
            DisposableEffect(
                window,
                appIconState.selected,
                closeToTrayEnabled,
                trayOpenLabel,
                trayQuitLabel,
            ) {
                if (!closeToTrayEnabled || !DesktopTraySettings.isSupported) {
                    onDispose {}
                } else {
                    val image = loadDesktopTrayImage(appIconState.selected.key)
                    if (image == null) {
                        DesktopTraySettings.setCloseToTray(false)
                        onDispose {}
                    } else {
                        val controller = DesktopSystemTrayIcon(
                            image = image,
                            openLabel = trayOpenLabel,
                            quitLabel = trayQuitLabel,
                        )
                        if (
                            controller.install(
                                onOpen = {
                                    windowState.isMinimized = false
                                    window.isVisible = true
                                    window.toFront()
                                    window.requestFocus()
                                },
                                onQuit = quitApplication,
                                onTogglePlayback = {
                                    PlayerControllerBridge.dispatch(PlayerCommand.TogglePlayback)
                                },
                            )
                        ) {
                            trayController.value = controller
                        } else {
                            DesktopTraySettings.setCloseToTray(false)
                        }
                        onDispose {
                            controller.remove()
                            if (trayController.value === controller) {
                                trayController.value = null
                            }
                        }
                    }
                }
            }
            LaunchedEffect(trayController.value) {
                val controller = trayController.value ?: return@LaunchedEffect
                AppPresenceState.current.collect { snapshot ->
                    val player = snapshot as? PresenceSnapshot.Player
                    val state = player?.let {
                        val title = listOfNotNull(
                            it.title.takeIf(String::isNotBlank),
                            it.episodeLabel?.takeIf(String::isNotBlank),
                        ).joinToString(" — ")
                        TrayPlaybackState(title = title, isPlaying = it.isPlaying)
                    }
                    controller.updatePlaybackState(state)
                }
            }
            LaunchedEffect(windowState) {
                var lastMaximized = wasMaximizedOnLastExit
                // Only persist geometry while windowed: fullscreen/native-Windows-fullscreen
                // coordinates aren't a meaningful "windowed position" to restore later.
                snapshotFlow {
                    if (windowState.isMinimized) null else Triple(windowState.placement, windowState.position, windowState.size)
                }.collect { geometry ->
                    val (placement, position, size) = geometry ?: return@collect
                    if (fullscreenController.isFullscreen(window)) return@collect
                    val maximized = placement == WindowPlacement.Maximized
                    if (lastMaximized != maximized) {
                        DesktopWindowModeStorage.saveWasMaximized(maximized)
                        lastMaximized = maximized
                    }
                    if (placement == WindowPlacement.Floating && position.isSpecified) {
                        DesktopWindowModeStorage.saveWindowedGeometry(
                            DesktopWindowGeometry(
                                x = position.x.value,
                                y = position.y.value,
                                width = size.width.value,
                                height = size.height.value,
                            ),
                        )
                    }
                }
            }
            DisposableEffect(window, windowState) {
                val unregisterFullscreenToggle = registerDesktopAppFullscreenToggle(
                    handler = { targetWindow ->
                        if (targetWindow == null || targetWindow === window) {
                            fullscreenController.toggle(window, windowState)
                            DesktopWindowModeStorage.saveWasFullscreen(
                                fullscreenController.isFullscreen(window),
                            )
                        }
                    },
                    isFullscreen = { targetWindow ->
                        (targetWindow == null || targetWindow === window) &&
                            fullscreenController.isFullscreen(window)
                    },
                )
                val uninstallFullscreenShortcuts = installDesktopAppFullscreenShortcuts(window)
                val untrackMaximizedBounds = window.trackMaximizedBoundsForCurrentScreen()
                onDispose {
                    fullscreenController.dispose(window)
                    uninstallFullscreenShortcuts()
                    untrackMaximizedBounds()
                    unregisterFullscreenToggle()
                }
            }

            if (smokePlayerUrl == null) {
                ClickableHandCursor(window)
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .platformTouchScroll(),
                ) {
                    CompositionLocalProvider(
                        LocalLaunchIcon provides appIconState.selected,
                        LocalAppIconPreview provides ::windowsIconPreview,
                    ) {
                        ProvideWindowsMotion { MiddleClickAutoscroll { App() } }
                    }
                }
            } else {
                // The player surface reads LocalNuvioPlatformDensity, which only
                // NuvioTheme provides — the bare smoke harness must supply it too.
                ProvideWindowsMotion {
                    NuvioTheme {
                        PlatformPlayerSurface(
                            sourceUrl = smokePlayerUrl,
                            modifier = Modifier.fillMaxSize(),
                            onControllerReady = {},
                            onSnapshot = {},
                            onError = {},
                        )
                    }
                }
            }
        }
    }
}

private fun loadDesktopTrayImage(iconKey: String): Image? {
    val path = "icons/app-icon-$iconKey-transparent.png"
    val stream = Thread.currentThread().contextClassLoader.getResourceAsStream(path)
    if (stream == null) {
        log.e { "Missing tray icon resource: $path" }
        return null
    }

    return try {
        val image = stream.use(ImageIO::read)
        if (image == null || image.width <= 0 || image.height <= 0) {
            log.e { "Invalid tray icon image: $path" }
            null
        } else {
            image
        }
    } catch (error: IOException) {
        log.e(error) { "Failed to read tray icon resource: $path" }
        null
    }
}

private fun installDesktopOpenUriHandler() {
    if (!Desktop.isDesktopSupported()) return
    val desktop = runCatching { Desktop.getDesktop() }.getOrNull() ?: return
    if (!desktop.isSupported(Desktop.Action.APP_OPEN_URI)) return

    runCatching {
        desktop.setOpenURIHandler { event ->
            event.uri
                ?.toString()
                ?.trim()
                ?.takeIf(::isDesktopAppUrl)
                ?.let(::handleAppUrl)
        }
    }
}

private fun handleDesktopLaunchArgs(args: Array<String>) {
    args.asSequence()
        .map(String::trim)
        .filter(::isDesktopAppUrl)
        .forEach(::handleAppUrl)
}

private fun isDesktopAppUrl(value: String): Boolean =
    value.startsWith("nuvio://", ignoreCase = true) ||
        value.startsWith("stremio://", ignoreCase = true)
