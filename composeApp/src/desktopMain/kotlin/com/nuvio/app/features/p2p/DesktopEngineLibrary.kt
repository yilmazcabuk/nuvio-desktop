package com.nuvio.app.features.p2p

import com.nuvio.app.core.storage.DesktopCache
import java.io.File
import java.util.Locale

internal object DesktopEngineLibrary {
    private const val LIBRARY_NAME = "nuvio_engine.dll"

    fun resolve(): File {
        val architecture = System.getProperty("os.arch").orEmpty().lowercase(Locale.ROOT)
        if (architecture !in setOf("amd64", "x86_64", "x64")) {
            throw P2pStreamingException("P2P streaming is not available for $architecture")
        }
        return packagedLibrary()
            ?: sourceLibrary()
            ?: extractedLibrary()
            ?: throw P2pStreamingException("The torrent engine library is not bundled for Windows")
    }

    private fun packagedLibrary(): File? =
        System.getProperty("compose.application.resources.dir")
            ?.takeIf(String::isNotBlank)
            ?.let { File(it, "native/windows/$LIBRARY_NAME") }
            ?.takeIf(File::isFile)

    private fun sourceLibrary(): File? =
        listOf(
            File("src/desktopMain/native/windows/engine/$LIBRARY_NAME"),
            File("composeApp/src/desktopMain/native/windows/engine/$LIBRARY_NAME"),
        ).firstOrNull(File::isFile)

    private fun extractedLibrary(): File? {
        val resource = DesktopEngineLibrary::class.java
            .getResource("/native/windows/$LIBRARY_NAME")
            ?: return null
        return DesktopCache.installVersionedResources("nuvio-engine/windows", mapOf(LIBRARY_NAME to resource))
            .resolve(LIBRARY_NAME)
            .toFile()
    }
}
