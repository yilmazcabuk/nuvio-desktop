package com.nuvio.app.features.p2p

import android.app.ActivityManager
import android.content.Context
import android.system.ErrnoException
import android.system.Os
import android.util.Log
import com.nuvio.engine.NuvioEngine
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

private const val TAG = "P2pStreamingEngine"

internal fun measureP2pPayloadBytes(
    cacheDirectory: File,
    storedBytes: (File) -> Long = ::allocatedFileBytes,
): Long = File(cacheDirectory, "payload")
    .walkTopDown()
    .filter { it.isFile }
    .sumOf(storedBytes)

private fun allocatedFileBytes(file: File): Long = try {
    val stat = Os.lstat(file.path)
    minOf(stat.st_size, stat.st_blocks * 512L)
} catch (_: ErrnoException) {
    0L
}

actual object P2pStreamingEngine : P2pStreams by AndroidTorrentEngine.playback {
    fun initialize(context: Context) = AndroidTorrentEngine.initialize(context)
}

private object AndroidTorrentEngine {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var appContext: Context? = null
    @Volatile private var running = false
    val playback = jvmTorrentPlayback(scope, ::open)

    fun initialize(context: Context) {
        appContext = context.applicationContext
        scope.launch {
            if (!running) refreshCacheStateFromDisk()
        }
    }

    private suspend fun open(configuration: P2pEngineConfiguration): P2pEngine {
        val context = requireContext()
        val native = NuvioEngine.create(
            configuration.jvmEngineConfig(
                File(context.noBackupFilesDir, "nuvio-engine/state"),
                File(context.cacheDir, "nuvio-engine"),
                memoryStorageCapacityBytes(context),
            ),
        )
        running = true
        Log.i(TAG, "Using Nuvio Engine ${NuvioEngine.version} (${NuvioEngine.protocolBackendVersion})")
        return JvmTorrentEngine(native) {
            running = false
            refreshCacheStateFromDisk()
        }
    }

    private fun memoryStorageCapacityBytes(context: Context): Long {
        val activityManager = context.getSystemService(ActivityManager::class.java)
        val memoryInfo = ActivityManager.MemoryInfo()
        activityManager?.getMemoryInfo(memoryInfo)
        return p2pMemoryStorageCapacityBytes(
            totalMemoryBytes = memoryInfo.totalMem,
            lowRamDevice = activityManager?.isLowRamDevice ?: true,
        )
    }

    private fun refreshCacheStateFromDisk() {
        val context = appContext ?: return
        try {
            playback.updateCache(measureP2pPayloadBytes(File(context.cacheDir, "nuvio-engine")), 0L)
        } catch (error: Exception) {
            Log.w(TAG, "Could not measure the torrent cache", error)
        }
    }

    private fun requireContext(): Context =
        appContext ?: throw P2pStreamingException("P2P streaming engine is not initialized")
}
