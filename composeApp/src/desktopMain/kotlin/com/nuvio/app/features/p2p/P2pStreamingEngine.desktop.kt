package com.nuvio.app.features.p2p

import co.touchlab.kermit.Logger
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.engine.NuvioEngine
import com.nuvio.engine.NuvioEngineRuntime
import com.sun.management.OperatingSystemMXBean
import java.lang.management.ManagementFactory

internal actual val platformTorrentStreams: P2pStreams = jvmTorrentPlayback(createEngine = DesktopTorrentEngine::open)

private object DesktopTorrentEngine {
    private val log = Logger.withTag("P2pStreamingEngine")
    private val runtime: NuvioEngineRuntime by lazy {
        NuvioEngineRuntime.load(DesktopEngineLibrary.resolve())
    }

    @Volatile private var engine: NuvioEngine? = null

    init {
        Runtime.getRuntime().addShutdownHook(
            Thread({ runCatching { engine?.close() } }, "nuvio-engine-shutdown"),
        )
    }

    suspend fun open(configuration: P2pEngineConfiguration): P2pEngine {
        removeLegacyTorrServerData()
        val stateDirectory = DesktopStorage.rootDir.resolve("nuvio-engine/state").toFile()
        val cacheDirectory = DesktopStorage.cacheDir.resolve("nuvio-engine").toFile()
        val activeRuntime = try {
            runtime
        } catch (error: LinkageError) {
            log.e(error) { "Nuvio Engine native library unavailable" }
            throw P2pStreamingException("The torrent engine library could not be loaded")
        }
        val created = activeRuntime.create(
            configuration.jvmEngineConfig(stateDirectory, cacheDirectory, memoryStorageCapacityBytes()),
        )
        engine = created
        log.i { "Using Nuvio Engine ${activeRuntime.version} (${activeRuntime.protocolBackendVersion})" }
        return JvmTorrentEngine(created) { engine = null }
    }

    private fun memoryStorageCapacityBytes(): Long {
        val totalMemoryBytes = (ManagementFactory.getOperatingSystemMXBean() as? OperatingSystemMXBean)
            ?.totalMemorySize
            ?: 0L
        return desktopP2pMemoryStorageCapacityBytes(totalMemoryBytes)
    }

    private fun removeLegacyTorrServerData() {
        val legacyDirectory = DesktopStorage.rootDir.resolve("torrserver").toFile()
        if (legacyDirectory.exists()) {
            runCatching { legacyDirectory.deleteRecursively() }
        }
    }
}
