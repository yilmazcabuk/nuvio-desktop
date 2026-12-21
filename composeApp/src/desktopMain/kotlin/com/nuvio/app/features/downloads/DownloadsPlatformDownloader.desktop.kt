package com.nuvio.app.features.downloads

import com.nuvio.app.core.storage.DesktopStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import java.awt.Desktop
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import kotlin.io.path.createDirectories

private val desktopDownloadHttpClient: HttpClient = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(60))
    .followRedirects(HttpClient.Redirect.NORMAL)
    .build()

internal actual object DownloadsPlatformDownloader {
    private val downloadsDir: File
        get() = File(DesktopStorage.rootDir.resolve("downloads").also { it.createDirectories() }.toUri())

    actual fun restoreItem(item: DownloadItem): DownloadItem = item.restorePaused()

    actual fun start(
        request: DownloadPlatformRequest,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
        onSuccess: (localFileUri: String, totalBytes: Long?) -> Unit,
        onFailure: (message: String) -> Unit,
        onPaused: () -> Unit,
    ): DownloadsTaskHandle {
        val job = SupervisorJob()
        val scope = CoroutineScope(job + Dispatchers.IO)

        scope.launch {
            val destination = File(downloadsDir, request.destinationFileName)
            val tempFile = File(downloadsDir, "${request.destinationFileName}.part")

            try {
                retryInterruptedDownload(tempFile::partialLength, transient = { it is IOException }) {
                    val totalBytes = request.transferFromSource(tempFile::partialLength) { source ->
                        transferToTempFile(source, tempFile, onProgress)
                    }

                    if (destination.exists()) {
                        destination.delete()
                    }
                    if (!tempFile.renameTo(destination)) {
                        tempFile.copyTo(destination, overwrite = true)
                        tempFile.delete()
                    }

                    val finalSize = destination.length()
                    onSuccess(destination.toURI().toString(), totalBytes ?: finalSize)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: IOException) {
                onFailure(error.message?.takeIf { it.isNotBlank() && it != "closed" } ?: "Connection lost")
            } catch (error: Throwable) {
                onFailure(error.message ?: "Download failed")
            }
        }.invokeOnCompletion { error ->
            if (error is CancellationException) onPaused()
        }

        return DesktopDownloadsTaskHandle(job)
    }

    actual fun removeFile(localFileUri: String?): Boolean {
        if (localFileUri.isNullOrBlank()) return false
        val file = localFileUri.toLocalFileOrNull() ?: return false
        return runCatching { file.delete() }.getOrDefault(false)
    }

    actual fun removePartialFile(destinationFileName: String): Boolean {
        val tempFile = File(downloadsDir, "$destinationFileName.part")
        if (!tempFile.exists()) return true
        return runCatching { tempFile.delete() }.getOrDefault(false)
    }

    actual fun resolveLocalFileUri(localFileUri: String?, destinationFileName: String): String? {
        localFileUri
            ?.toLocalFileOrNull()
            ?.takeIf { it.exists() }
            ?.let { return it.toURI().toString() }

        val fileName = destinationFileName.trim().takeIf { it.isNotBlank() }
            ?: localFileUri?.toLocalFileOrNull()?.name?.takeIf { it.isNotBlank() }
            ?: return null
        return File(downloadsDir, fileName).takeIf { it.exists() }?.toURI()?.toString()
    }

    actual fun openDownloadsDirectory(): Boolean {
        val directory = downloadsDir
        val desktop = runCatching { Desktop.getDesktop() }.getOrNull()

        if (desktop != null && Desktop.isDesktopSupported() && desktop.isSupported(Desktop.Action.OPEN)) {
            val opened = runCatching { desktop.open(directory) }.isSuccess
            if (opened) return true
        }

        return openDirectoryWithPlatformCommand(directory)
    }

    /** Downloads into [tempFile], resuming from its current length when possible. Returns the total size if known. */
    private suspend fun transferToTempFile(
        request: DownloadPlatformRequest,
        tempFile: File,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ): Long? {
        val offset = tempFile.partialLength()
        val (resumeFromBytes, response) = resumeDownload(
            offset = offset,
            request = { start -> sendDownloadRequest(request, start.takeIf { it > 0L }) },
            mustRestart = { response ->
                response.statusCode() == 416 ||
                    (response.statusCode() == 206 && response.contentRange()?.start != offset)
            },
            discard = { it.body().close() },
        )

        val statusCode = response.statusCode()
        val freshRangeEndExclusive = if (statusCode == 206 && resumeFromBytes == 0L) {
            val range = response.contentRange()
            if (range == null || range.start != 0L || range.total == null) {
                response.body().close()
                error("Download server returned an unusable byte range for a full request")
            }
            range.end + 1L
        } else {
            null
        }
        if (statusCode !in 200..299) {
            response.body().close()
            if (isTransientDownloadStatus(statusCode)) {
                throw IOException("Download failed with HTTP $statusCode")
            }
            error("Download failed with HTTP $statusCode")
        }

        val resume = resolveDownloadResume(
            resumeFromBytes, statusCode,
            response.headers().firstValue("Content-Range").orElse(null),
            response.headers().firstValue("Content-Length").orElse(null)?.toLongOrNull(),
        )
        if (!resume.append && tempFile.exists()) tempFile.delete()
        val totalBytes = resume.total
        var downloadedBytes = resume.start
        onProgress(downloadedBytes, totalBytes)
        var lastProgressAtNanos = System.nanoTime()

        response.body().use { input ->
            FileOutputStream(tempFile, resume.append).use { output ->
                val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = runInterruptible { input.read(buffer) }
                    if (read <= 0) break
                    if (freshRangeEndExclusive != null && read > freshRangeEndExclusive - downloadedBytes) {
                        throw IOException("Download server returned more bytes than its Content-Range")
                    }
                    output.write(buffer, 0, read)
                    downloadedBytes += read.toLong()
                    val now = System.nanoTime()
                    if (now - lastProgressAtNanos >= ProgressIntervalNanos) {
                        lastProgressAtNanos = now
                        onProgress(downloadedBytes, totalBytes)
                    }
                }
                output.flush()
            }
        }
        onProgress(downloadedBytes, totalBytes)

        // A server that ends the stream early would otherwise leave a truncated file marked as completed.
        if (totalBytes != null && downloadedBytes < totalBytes) {
            throw IOException("Connection closed after $downloadedBytes of $totalBytes bytes")
        }
        return totalBytes
    }

    private suspend fun sendDownloadRequest(
        request: DownloadPlatformRequest,
        rangeStart: Long?,
    ): HttpResponse<java.io.InputStream> {
        val builder = HttpRequest.newBuilder()
            .uri(URI(request.sourceUrl))
            .timeout(Duration.ofSeconds(60))
            .GET()
        request.sourceHeaders.forEach { (key, value) ->
            if (key.isNotBlank() && value.isNotBlank()) {
                builder.header(key, value)
            }
        }
        if (rangeStart != null && rangeStart > 0L) {
            builder.header("Range", "bytes=$rangeStart-")
        }
        return runInterruptible { desktopDownloadHttpClient.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream()) }
    }
}

private fun openDirectoryWithPlatformCommand(directory: File): Boolean {
    val osName = System.getProperty("os.name").orEmpty().lowercase()
    val command = when {
        osName.contains("mac") -> listOf("open", directory.absolutePath)
        osName.contains("win") -> listOf("explorer", directory.absolutePath)
        else -> listOf("xdg-open", directory.absolutePath)
    }
    return runCatching { ProcessBuilder(command).start() }.isSuccess
}

private class DesktopDownloadsTaskHandle(
    private val job: Job,
) : DownloadsTaskHandle {
    override fun cancel() {
        job.cancel()
    }
}

private const val ProgressIntervalNanos = 1_000_000_000L

private fun File.partialLength(): Long =
    takeIf { it.exists() }?.length()?.coerceAtLeast(0L) ?: 0L

private fun String.toLocalFileOrNull(): File? =
    runCatching {
        if (startsWith("file:")) {
            File(URI(this))
        } else {
            File(this)
        }
    }.getOrNull()

private fun HttpResponse<*>.contentRange(): DownloadRange? =
    parseDownloadRange(headers().firstValue("Content-Range").orElse(null))
