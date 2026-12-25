package com.nuvio.app.core.window

import co.touchlab.kermit.Logger
import com.nuvio.app.core.storage.DesktopSecretProtector
import java.io.BufferedReader
import java.io.Closeable
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.channels.FileChannel
import java.nio.channels.FileLock
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

internal sealed interface SingleInstanceResult {
    data class Primary(val handle: DesktopSingleInstance) : SingleInstanceResult
    data object ForwardedToExisting : SingleInstanceResult
}

internal class DesktopSingleInstance private constructor(
    private val lockChannel: FileChannel,
    private val lock: FileLock,
    private val ipcFile: Path,
    private val serverSocket: ServerSocket,
    private val closed: AtomicBoolean,
) : Closeable {
    @Volatile
    private var focusHandler: () -> Unit = {}

    @Volatile
    private var urlHandler: (String) -> Unit = {}

    fun setHandlers(
        onFocus: () -> Unit,
        onOpenUrl: (String) -> Unit,
    ) {
        focusHandler = onFocus
        urlHandler = onOpenUrl
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        runCatching { serverSocket.close() }
        runCatching { Files.deleteIfExists(ipcFile) }
        runCatching { lock.release() }
        runCatching { lockChannel.close() }
    }

    companion object {
        private val log = Logger.withTag("DesktopSingleInstance")
        private const val LOCK_FILE_NAME = "instance.lock"
        private const val IPC_FILE_NAME = "instance.ipc"
        private const val CONNECT_TIMEOUT_MS = 1_500
        private const val READ_TIMEOUT_MS = 1_500

        fun acquireOrForward(
            directory: Path,
            launchUrls: List<String>,
            onFocus: () -> Unit = {},
            onOpenUrl: (String) -> Unit = {},
        ): SingleInstanceResult {
            Files.createDirectories(directory)
            val lockFile = directory.resolve(LOCK_FILE_NAME)
            val ipcFile = directory.resolve(IPC_FILE_NAME)
            val channel = FileChannel.open(
                lockFile,
                StandardOpenOption.CREATE,
                StandardOpenOption.WRITE,
            )
            DesktopSecretProtector.applyOwnerOnlyPermissions(lockFile, isDirectory = false)
            val lock = runCatching { channel.tryLock() }.getOrNull()
            if (lock == null) {
                runCatching { channel.close() }
                if (forwardToExisting(ipcFile, launchUrls)) {
                    return SingleInstanceResult.ForwardedToExisting
                }
                log.w { "Could not forward launch args to existing instance; continuing startup" }
                // Fallback dummy handle if existing process is unresponsive
                return SingleInstanceResult.Primary(createUnboundFallback(ipcFile))
            }

            val token = generateToken()
            val serverSocket = ServerSocket(0, 16, InetAddress.getLoopbackAddress())
            Files.writeString(
                ipcFile,
                "${serverSocket.localPort}\n$token\n",
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE,
            )
            DesktopSecretProtector.applyOwnerOnlyPermissions(ipcFile, isDirectory = false)

            val closed = AtomicBoolean(false)
            val instance = DesktopSingleInstance(
                lockChannel = channel,
                lock = lock,
                ipcFile = ipcFile,
                serverSocket = serverSocket,
                closed = closed,
            ).apply {
                setHandlers(onFocus = onFocus, onOpenUrl = onOpenUrl)
            }

            thread(name = "nuvio-single-instance-ipc", isDaemon = true) {
                acceptLoop(serverSocket, token, closed, instance)
            }

            return SingleInstanceResult.Primary(instance)
        }

        private fun createUnboundFallback(ipcFile: Path): DesktopSingleInstance {
            val serverSocket = ServerSocket(0, 1, InetAddress.getLoopbackAddress()).apply { close() }
            val tempFile = Files.createTempFile("nuvio-fallback-lock-", ".tmp")
            val channel = FileChannel.open(tempFile, StandardOpenOption.WRITE, StandardOpenOption.DELETE_ON_CLOSE)
            val lock = channel.lock()
            return DesktopSingleInstance(
                lockChannel = channel,
                lock = lock,
                ipcFile = ipcFile,
                serverSocket = serverSocket,
                closed = AtomicBoolean(true),
            )
        }

        private fun acceptLoop(
            serverSocket: ServerSocket,
            expectedToken: String,
            closed: AtomicBoolean,
            instance: DesktopSingleInstance,
        ) {
            while (!closed.get() && !serverSocket.isClosed) {
                val client = runCatching { serverSocket.accept() }.getOrNull() ?: continue
                runCatching {
                    client.soTimeout = READ_TIMEOUT_MS
                    client.use { socket ->
                        val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                        val writer = OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                        val authLine = reader.readLine() ?: return@use
                        if (authLine != "TOKEN $expectedToken") {
                            writer.write("ERR\n")
                            writer.flush()
                            return@use
                        }
                        var focusRequested = false
                        val urls = mutableListOf<String>()
                        while (true) {
                            val line = reader.readLine() ?: break
                            when {
                                line == "END" -> break
                                line == "FOCUS" -> focusRequested = true
                                line.startsWith("URL ") -> {
                                    val url = line.removePrefix("URL ").trim()
                                    if (url.isNotEmpty()) urls += url
                                }
                            }
                        }
                        writer.write("OK\n")
                        writer.flush()
                        if (focusRequested) {
                            runCatching { instance.focusHandler() }
                        }
                        urls.forEach { url ->
                            runCatching { instance.urlHandler(url) }
                        }
                    }
                }.onFailure { error ->
                    if (!closed.get()) log.w(error) { "Single-instance IPC client handling failed" }
                }
            }
        }

        private fun forwardToExisting(ipcFile: Path, launchUrls: List<String>): Boolean {
            if (!Files.exists(ipcFile)) return false
            val lines = runCatching { Files.readAllLines(ipcFile, StandardCharsets.UTF_8) }.getOrNull() ?: return false
            if (lines.size < 2) return false
            val port = lines[0].trim().toIntOrNull() ?: return false
            val token = lines[1].trim().takeIf { it.isNotEmpty() } ?: return false

            return runCatching {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(InetAddress.getLoopbackAddress(), port), CONNECT_TIMEOUT_MS)
                    socket.soTimeout = READ_TIMEOUT_MS
                    val writer = OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8)
                    val reader = BufferedReader(InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8))
                    writer.write("TOKEN $token\n")
                    writer.write("FOCUS\n")
                    launchUrls.forEach { url ->
                        val sanitized = url.replace("\r", "").replace("\n", "").trim()
                        if (sanitized.isNotEmpty()) {
                            writer.write("URL $sanitized\n")
                        }
                    }
                    writer.write("END\n")
                    writer.flush()
                    reader.readLine() == "OK"
                }
            }.getOrDefault(false)
        }

        private fun generateToken(): String {
            val bytes = ByteArray(24)
            SecureRandom().nextBytes(bytes)
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}
