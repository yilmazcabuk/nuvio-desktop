package com.nuvio.app.features.player

import java.io.File
import java.util.UUID

internal data class VideoHandler(
    val executable: File,
    val name: String,
    val arguments: List<String> = emptyList(),
)

internal fun installedPlayers(
    environment: Map<String, String> = System.getenv(),
    home: File = File(System.getProperty("user.home")),
    handlers: List<VideoHandler> = emptyList(),
): List<InstalledPlayer> {
    val searchPath = environment["PATH"].orEmpty().split(File.pathSeparatorChar)
        .map(::File).filter(File::isAbsolute)
    val players = listOf(ExternalPlayerApp("mpv", "mpv"), ExternalPlayerApp("vlc", "VLC"))
    val known = players.mapNotNull { app ->
        val candidates = buildList {
            val path = if (app.id == "vlc") "VideoLAN/VLC/vlc.exe" else "mpv/mpv.exe"
            listOf("ProgramFiles", "ProgramFiles(x86)", "ProgramW6432").forEach { key ->
                environment[key]?.let { add(File(it, path)) }
            }
            environment["LOCALAPPDATA"]?.let { add(File(it, "Programs/$path")) }
            add(File(home, "scoop/apps/${app.id}/current/${app.id}.exe"))
            searchPath.forEach { add(File(it, "${app.id}.exe")) }
        }
        candidates.firstOrNull { it.isAbsolute && it.isFile && it.canExecute() }
            ?.let { InstalledPlayer(app, it) }
    }
    val discovered = handlers.mapNotNull { it.toPlayer() }.sortedBy { it.app.name.lowercase() }
    return (known + discovered).distinctBy { it.app.id }
}

internal fun VideoHandler.toPlayer(custom: Boolean = false): InstalledPlayer? {
    if (!executable.isAbsolute) return null
    if (!executable.extension.equals("exe", true) || !executable.isFile || !executable.canExecute()) return null
    val protocol = when (executable.nameWithoutExtension.lowercase()) {
        "mpv" -> "mpv"
        "vlc" -> "vlc"
        else -> null
    }
    val key = (listOf(executable.absolutePath) + arguments).joinToString("\u0000")
    val keyId = UUID.nameUUIDFromBytes(key.encodeToByteArray())
    val id = if (custom) "custom-$keyId" else protocol ?: "app-$keyId"
    val label = when (protocol) {
        "mpv" -> "mpv"
        "vlc" -> "VLC"
        else -> name
    }
    val displayName = if (custom && protocol != null) "$label (${executable.parentFile.name})" else label
    val app = ExternalPlayerApp(id, displayName)
    return InstalledPlayer(app, executable, arguments, protocol)
}
