package com.nuvio.app.features.player

import java.io.File
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DesktopVideoPlayersTest {
    private val request = ExternalPlayerPlaybackRequest(
        sourceUrl = "https://example.invalid/video%20clip?quality=hd&name=two",
        title = "A series",
        resumePositionMs = 42_500L,
    )

    @Test
    fun registeredPlayersAreDeduplicatedAndMissingAppsAreSkipped() = withFolder { folder ->
        val mpv = folder.binary("mpv.exe")
        val viewer = folder.binary("Video player.exe")
        val handlers = listOf(VideoHandler(mpv, "mpv player"), VideoHandler(viewer, "Viewer", listOf("/play")))
        fun discover() = installedPlayers(mapOf("PATH" to folder.path), folder, handlers + handlers)
        val players = discover()
        assertEquals(listOf("mpv", "Viewer"), players.map { it.app.name })
        assertTrue("--start=42.5" in assertNotNull(players.first().command(request)))
        val generic = players.last()
        assertFalse(generic.app.supportsPlaybackOptions)
        assertEquals(listOf(viewer.path, "/play", request.sourceUrl), generic.command(request))
        assertNull(generic.command(request.copy(sourceHeaders = mapOf("Authorization" to "private"))))
        assertNull(generic.command(request.copy(sourceUrl = "javascript:alert(1)")))
        assertEquals(generic.app.id, discover().last().app.id)
        viewer.delete()
        assertEquals(listOf("mpv"), discover().map { it.app.name })
    }

    @Test
    fun onlyWindowsExecutablesAreAccepted() = withFolder { folder ->
        assertNull(VideoHandler(folder.binary("viewer.cmd"), "Viewer").toPlayer())
        assertNull(VideoHandler(folder.resolve("folder.exe").apply { mkdir() }, "Viewer").toPlayer())
        assertNotNull(VideoHandler(folder.binary("Viewer.EXE"), "Viewer").toPlayer())
    }

    private fun File.binary(name: String) = resolve(name).apply {
        createNewFile()
        setExecutable(true)
    }

    private fun withFolder(test: (File) -> Unit) {
        val folder = createTempDirectory("Player apps ").toFile()
        try {
            test(folder)
        } finally {
            folder.deleteRecursively()
        }
    }
}
