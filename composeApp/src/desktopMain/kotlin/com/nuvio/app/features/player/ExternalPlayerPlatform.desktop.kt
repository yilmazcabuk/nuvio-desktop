package com.nuvio.app.features.player

import com.nuvio.app.features.player.desktop.DesktopPlaybackUserAgent
import java.awt.FileDialog
import java.awt.Frame
import java.awt.KeyboardFocusManager
import java.io.File
import java.net.URI

internal actual object ExternalPlayerPlatform {
    actual fun defaultPlayerId(): String? = null

    @Volatile
    private var handlers: List<VideoHandler>? = null

    private fun players(refresh: Boolean = false): List<InstalledPlayer> {
        val registered = if (refresh) null else handlers
        val current = registered ?: windowsVideoPlayers().also { handlers = it }
        val installed = installedPlayers(handlers = current)
        val custom = PlayerSettingsStorage.loadCustomPlayerPath()?.let { customPlayer(File(it)) } ?: return installed
        return installed.filterNot { it.executable == custom.executable } + custom
    }

    private fun customPlayer(file: File): InstalledPlayer? {
        return VideoHandler(file, file.nameWithoutExtension).toPlayer(custom = true)
    }

    internal fun selectCustomPlayer(file: File): ExternalPlayerApp? {
        val player = customPlayer(file) ?: return null
        players().firstOrNull { it.executable == player.executable }?.let { return it.app }
        PlayerSettingsStorage.saveCustomPlayerPath(file.absolutePath)
        return player.app
    }

    actual fun chooseCustomPlayer(title: String): ExternalPlayerApp? {
        val owner = KeyboardFocusManager.getCurrentKeyboardFocusManager().activeWindow as? Frame
        val dialog = FileDialog(owner, title, FileDialog.LOAD)
        try {
            dialog.setFilenameFilter { _, name -> name.endsWith(".exe", ignoreCase = true) }
            dialog.isVisible = true
            val file = dialog.files.firstOrNull() ?: return null
            return requireNotNull(selectCustomPlayer(file))
        } finally {
            dialog.dispose()
        }
    }

    actual fun availablePlayers(refresh: Boolean): List<ExternalPlayerApp> =
        players(refresh).map { it.app }

    actual fun open(
        request: ExternalPlayerPlaybackRequest,
        playerId: String?,
    ): ExternalPlayerOpenResult = when (val intent = buildIntent(request, playerId)) {
        ExternalPlayerIntentResult.NotConfigured -> ExternalPlayerOpenResult.NotConfigured
        ExternalPlayerIntentResult.Failed -> ExternalPlayerOpenResult.Failed
        is ExternalPlayerIntentResult.Success -> {
            val process = launchExternalPlayer(intent.intent) { result ->
                result?.let { recordExternalPlaybackProgress(it, null) }
            }
            if (process != null) ExternalPlayerOpenResult.Opened else ExternalPlayerOpenResult.Failed
        }
    }

    actual fun buildIntent(
        request: ExternalPlayerPlaybackRequest,
        playerId: String?,
    ): ExternalPlayerIntentResult {
        val player = players().firstOrNull { playerId == null || it.app.id == playerId }
            ?: return ExternalPlayerIntentResult.NotConfigured
        val command = player.command(request) ?: return ExternalPlayerIntentResult.Failed
        return ExternalPlayerIntentResult.Success(DesktopPlayerIntent(command, player.protocol, request))
    }
}

internal class InstalledPlayer(
    app: ExternalPlayerApp,
    val executable: File,
    private val arguments: List<String> = emptyList(),
    val protocol: String? = app.id,
) {
    val app = app.copy(
        supportedHeaders = when (protocol) {
            "mpv" -> setOf("user-agent", "referer", "referrer", "origin")
            "vlc" -> setOf("user-agent", "referer", "referrer")
            else -> emptySet()
        },
    )

    fun command(request: ExternalPlayerPlaybackRequest): List<String>? {
        val source = request.sourceUrl.trim()
        val uri = runCatching { URI(source) }.getOrNull() ?: return null
        val media = when (uri.scheme?.lowercase()) {
            "http", "https" -> source.takeIf { uri.host != null }
            "file" -> localPath(source)
            else -> null
        } ?: return null
        if (!app.acceptsHeaders(request.sourceHeaders)) return null
        if (!app.supportsPlaybackOptions) {
            return listOf(executable.absolutePath) + arguments + media
        }
        val headers = sanitizePlaybackHeaders(request.sourceHeaders).mapKeys { it.key.lowercase() }
        val userAgent = DesktopPlaybackUserAgent.userAgent(headers)
        val referrer = headers["referer"] ?: headers["referrer"]
        val isMpv = protocol == "mpv"
        val start = request.resumePositionMs.takeIf { it > 0 }?.div(1000.0)
        val title = request.buildPlayerTitle(includeEpisodeTitle = true).filterNot(Char::isISOControl)
        val subtitles = request.subtitles.orEmpty().mapNotNull { localPath(it.url) }.distinct()
        return buildList {
            add(executable.absolutePath)
            if (isMpv) {
                add("--no-terminal")
                if (title.isNotBlank()) add("--force-media-title=$title")
                if (start != null) add("--start=$start")
                if (userAgent != null) add("--user-agent=$userAgent")
                if (referrer != null) add("--referrer=$referrer")
                headers["origin"]?.let { add("--http-header-fields-append=Origin: $it") }
                subtitles.forEach { add("--sub-file=$it") }
            } else {
                add("--no-one-instance")
                add("--play-and-exit")
                if (title.isNotBlank()) add("--meta-title=$title")
                if (start != null) add("--start-time=$start")
                if (referrer != null) add("--http-referrer=$referrer")
                subtitles.firstOrNull()?.let { add("--sub-file=$it") }
            }
            add("--")
            add(media)
            if (!isMpv && userAgent != null) add(":http-user-agent=$userAgent")
        }
    }

    private fun localPath(url: String): String? =
        runCatching { File(URI(url)) }.getOrNull()?.takeIf(File::isFile)?.absolutePath
}
