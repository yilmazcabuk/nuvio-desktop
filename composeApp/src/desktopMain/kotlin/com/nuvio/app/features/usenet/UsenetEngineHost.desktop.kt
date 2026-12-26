package com.nuvio.app.features.usenet

import com.nuvio.app.core.storage.DesktopCache
import com.nuvio.app.core.storage.DesktopStorage
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Gradle pins the Windows x64 executable and packages it in the application JAR. */
internal object DesktopUsenetEngineBinary {
    /** Set to an engine built from source to run it instead, as `-Dnuvio.usenet.engine=/path`. */
    private const val OVERRIDE_PROPERTY = "nuvio.usenet.engine"

    private const val FILE_NAME = "nuvio-usenet.exe"
    val isAvailable: Boolean =
        System.getProperty("os.arch").orEmpty().lowercase(Locale.ROOT) in setOf("amd64", "x86_64", "x64")

    /** The executable to start; null when this build has none. */
    fun resolve(): File? {
        if (!isAvailable) return null
        System.getProperty(OVERRIDE_PROPERTY)?.takeIf(String::isNotBlank)?.let { return File(it).takeIf(File::isFile) }
        return packaged() ?: extracted()
    }

    private fun packaged(): File? =
        System.getProperty("compose.application.resources.dir")
            ?.takeIf(String::isNotBlank)
            ?.let { File(it, "native/windows/$FILE_NAME") }
            ?.takeIf(File::isFile)

    private fun extracted(): File? {
        val resource = DesktopUsenetEngineBinary::class.java.getResource("/native/windows/$FILE_NAME") ?: return null
        return DesktopCache.installVersionedResources("nuvio-usenet/windows", mapOf(FILE_NAME to resource))
            .resolve(FILE_NAME)
            .toFile()
    }
}

/** Runs the engine as a child process. */
internal class DesktopUsenetEngineHost : UsenetEngineHost {
    @Volatile private var process: Process? = null

    private val reader = Executors.newCachedThreadPool { runnable ->
        Thread(runnable, "usenet-sidecar-io").apply { isDaemon = true }
    }

    override val nzbCacheDir: String
        get() = DesktopStorage.cacheDir.resolve(UsenetSidecar.NZB_CACHE_DIR).toString()

    // The engine reads the system's trust store itself on Windows.
    override fun certificates(): List<String> = emptyList()

    override fun start(bootstrap: String, mark: (String) -> Unit): String {
        val binary = DesktopUsenetEngineBinary.resolve()
        if (binary == null || !binary.canExecute()) {
            throw UsenetPreparationException("The Usenet engine is missing from this build.", UsenetPreparationException.Scope.ENGINE)
        }
        val child = ProcessBuilder(binary.absolutePath).start()
        mark("sidecar_spawned")
        process = child
        reader.execute { drainQuietly(child.errorStream) }
        // Keep stdin open until stop. When the app exits, even abruptly, the pipe closes and the
        // engine stops on its own.
        child.outputStream.write((bootstrap + "\n").toByteArray())
        child.outputStream.flush()
        mark("sidecar_bootstrap_sent")
        val ready = reader.submit<String> {
            child.inputStream.bufferedReader().readLine() ?: throw IOException("Usenet engine exited before startup")
        }
        try {
            return ready.get(15, TimeUnit.SECONDS)
        } catch (e: Exception) {
            ready.cancel(true)
            throw e
        }
    }

    override fun isRunning(): Boolean = process?.isAlive == true

    override fun stop() {
        val child = process ?: return
        process = null
        runCatching { child.outputStream.close() }
        runCatching { if (!child.waitFor(2, TimeUnit.SECONDS)) child.destroyForcibly() }
        runCatching { child.inputStream.close() }; runCatching { child.errorStream.close() }
    }

    override fun clearNzbCache() {
        File(nzbCacheDir).listFiles()?.forEach { it.delete() }
    }

    private companion object {
        /**
         * Reads the engine's stderr until it ends, keeping none of it: no credentials in the app's logs.
         * Stopping the engine closes the stream under this read, which then throws.
         */
        fun drainQuietly(input: InputStream) {
            try {
                input.use { stream ->
                    val bytes = ByteArray(4096)
                    while (stream.read(bytes) >= 0) {
                        // Discarded.
                    }
                }
            } catch (_: IOException) {
            }
        }
    }
}
