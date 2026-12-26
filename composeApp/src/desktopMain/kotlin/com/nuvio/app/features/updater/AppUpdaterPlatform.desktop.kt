package com.nuvio.app.features.updater

import com.nuvio.app.core.build.AppVersionConfig
import com.nuvio.app.core.storage.DesktopStorage
import com.nuvio.app.features.updater.application.UpdateInstaller
import com.nuvio.app.features.updater.domain.AppUpdateAssetSelector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.updates_download_failed
import nuvio.composeapp.generated.resources.updates_download_failed_http
import nuvio.composeapp.generated.resources.updates_downloaded_file_missing
import nuvio.composeapp.generated.resources.updates_empty_download_body
import org.jetbrains.compose.resources.getString
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration
import java.util.Locale
import co.touchlab.kermit.Logger
import kotlin.concurrent.thread
import kotlin.io.path.createDirectories
import kotlin.system.exitProcess

private const val desktopUpdaterPreferencesName = "nuvio_updater"
private const val ignoredTagKey = "ignored_release_tag"
private const val updateChannelKey = "update_channel"
private const val checksumManifestFileName = "SHA256SUMS.txt"
private val updaterLog = Logger.withTag("DesktopUpdater")

private val desktopUpdaterHttpClient: HttpClient = HttpClient.newBuilder()
    .connectTimeout(Duration.ofSeconds(60))
    .followRedirects(HttpClient.Redirect.NORMAL)
    .build()

actual object AppUpdaterPlatform : UpdateInstaller {
    private val store = DesktopStorage.store(desktopUpdaterPreferencesName)
    @Volatile
    private var shutdownHandler: (() -> Unit)? = null
    actual val isDebugBuild: Boolean = false
    actual val hasSingleUpdateChannel: Boolean = true

    internal fun registerShutdownHandler(handler: (() -> Unit)?) {
        shutdownHandler = handler
    }

    actual val isSupported: Boolean = true

    actual val releaseSource: AppUpdateReleaseSource = AppUpdateReleaseSource(
        owner = "NuvioMedia",
        repo = "NuvioDesktop",
        channelBranch = null,
        includePrereleases = true,
        userAgent = "NuvioDesktop",
    )

    actual val assetSelector = AppUpdateAssetSelector(
        fileExtensions = listOf(".msi", ".exe"),
        preferredNameFragments = desktopArchitectureFragments() + listOf("windows", "win"),
        fallbackNameFragments = listOf("universal", "all"),
    )

    actual val currentVersionName: String = AppVersionConfig.VERSION_NAME

    actual fun getIgnoredTag(): String? = store.getString(ignoredTagKey)

    actual fun setIgnoredTag(tag: String?) {
        store.putString(ignoredTagKey, tag)
    }

    actual fun getUpdateChannel(): String? = store.getString(updateChannelKey)

    actual fun setUpdateChannel(channel: String) {
        store.putString(updateChannelKey, channel)
    }

    actual override fun deleteDownloadedUpdate(path: String) {
        File(path).delete()
    }

    actual override suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            clearDir(updatesDir())
            val safeName = assetName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val destination = File(updatesDir(), safeName)
            val tempFile = File(updatesDir(), "$safeName.part")

            val request = HttpRequest.newBuilder()
                .uri(URI(assetUrl))
                .GET()
                .build()
            val response = desktopUpdaterHttpClient.send(request, HttpResponse.BodyHandlers.ofInputStream())
            if (response.statusCode() !in 200..299) {
                runCatching { response.body()?.close() }
                error(getString(Res.string.updates_download_failed_http, response.statusCode()))
            }

            val totalBytes = response.headers().firstValue("Content-Length").orElse(null)
                ?.toLongOrNull()
                ?.takeIf { it > 0L }
            var downloadedBytes = 0L
            try {
                response.body()?.use { input ->
                    FileOutputStream(tempFile).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            downloadedBytes += read.toLong()
                            onProgress(downloadedBytes, totalBytes)
                        }
                        output.flush()
                    }
                } ?: error(getString(Res.string.updates_empty_download_body))

                if (totalBytes != null && downloadedBytes != totalBytes) {
                    error(getString(Res.string.updates_download_failed))
                }

                verifyDownloadedChecksum(assetUrl = assetUrl, assetName = assetName, file = tempFile)

                if (!tempFile.renameTo(destination)) {
                    tempFile.copyTo(destination, overwrite = true)
                    tempFile.delete()
                }
                destination.absolutePath
            } catch (t: Throwable) {
                if (tempFile.exists()) tempFile.delete()
                throw t
            }
        }
    }

    actual override fun canInstallDownloadedUpdate(): Boolean = true

    actual fun openInstallPermissionSettings() = Unit

    actual override fun installDownloadedUpdate(path: String): Result<Unit> = runCatching {
        val updateFile = File(path)
        check(updateFile.exists()) { runBlocking { getString(Res.string.updates_downloaded_file_missing) } }

        ProcessBuilder(windowsInstallerCommand(updateFile)).start()
        scheduleAppExit()
    }

    private fun updatesDir(): File =
        File(DesktopStorage.rootDir.resolve("updates").also { it.createDirectories() }.toUri())

    private fun clearDir(dirPath: File) {
        if (dirPath.exists() and dirPath.isDirectory) {
            dirPath.listFiles()?.forEach { file ->
                file.deleteRecursively()
            }
        }
    }

    private fun scheduleAppExit() {
        val shutdown = shutdownHandler
        thread(name = "nuvio-updater-exit", isDaemon = true) {
            Thread.sleep(500)
            if (shutdown != null) {
                runCatching { shutdown() }
                    .onFailure { error -> updaterLog.w(error) { "Graceful shutdown before update failed" } }
                Thread.sleep(1_500)
            }
            exitProcess(0)
        }
    }
}

private fun desktopArchitectureFragments(): List<String> {
    val arch = System.getProperty("os.arch").orEmpty().lowercase(Locale.ROOT)
    return when {
        arch == "aarch64" || arch == "arm64" -> listOf("arm64", "aarch64")
        arch == "x86" || arch == "i386" || arch == "i686" -> listOf("x86", "i386", "i686")
        arch.contains("64") -> listOf("x64", "x86_64", "amd64")
        else -> emptyList()
    }
}

internal fun windowsInstallerCommand(updateFile: File): List<String> {
    if (!updateFile.extension.equals("msi", ignoreCase = true)) {
        return listOf(updateFile.absolutePath)
    }

    return listOf("msiexec", "/i", updateFile.absolutePath)
}

internal fun verifyDownloadedChecksum(
    assetUrl: String,
    assetName: String,
    file: File,
    fetchManifest: (String) -> String? = ::fetchChecksumManifest,
) {
    val manifestUrl = checksumManifestUrl(assetUrl)
        ?: error("Could not resolve checksum manifest URL for $assetName; refusing to install unverified update.")
    val manifestText = fetchManifest(manifestUrl)
        ?: error("Checksum manifest unavailable at $manifestUrl; refusing to install unverified update.")
    val expectedSha256 = parseExpectedSha256(manifestText, assetName)
        ?: error("No checksum entry for $assetName in $manifestUrl; refusing to install unverified update.")
    val actualSha256 = computeFileSha256(file)
    check(actualSha256.equals(expectedSha256, ignoreCase = true)) {
        "Downloaded update checksum mismatch for $assetName (expected $expectedSha256, got $actualSha256)."
    }
}

private fun fetchChecksumManifest(manifestUrl: String): String? = runCatching {
    val request = HttpRequest.newBuilder()
        .uri(URI(manifestUrl))
        .timeout(Duration.ofSeconds(15))
        .GET()
        .build()
    val response = desktopUpdaterHttpClient.send(request, HttpResponse.BodyHandlers.ofString())
    if (response.statusCode() !in 200..299) {
        updaterLog.w { "Checksum manifest unavailable at $manifestUrl (HTTP ${response.statusCode()})" }
        return@runCatching null
    }
    response.body()
}.onFailure { error ->
    updaterLog.w(error) { "Failed to fetch checksum manifest at $manifestUrl" }
}.getOrNull()

internal fun checksumManifestUrl(assetUrl: String): String? {
    val uri = runCatching { URI(assetUrl) }.getOrNull() ?: return null
    val path = uri.rawPath ?: return null
    val lastSlash = path.lastIndexOf('/')
    if (lastSlash < 0) return null
    val parentPath = path.substring(0, lastSlash + 1)
    return runCatching {
        URI(uri.scheme, uri.rawAuthority, parentPath + checksumManifestFileName, null, null).toASCIIString()
    }.getOrNull()
}

internal fun parseExpectedSha256(manifest: String, assetName: String): String? {
    val targetName = File(assetName).name
    val lineRegex = Regex("""^([0-9a-fA-F]{64})\s+\*?(.+)$""")
    return manifest.lineSequence()
        .map(String::trim)
        .filter { it.isNotEmpty() && !it.startsWith('#') }
        .firstNotNullOfOrNull { line ->
            val match = lineRegex.matchEntire(line) ?: return@firstNotNullOfOrNull null
            val hash = match.groupValues[1].lowercase(Locale.ROOT)
            val entryName = File(match.groupValues[2].trim()).name
            if (entryName == targetName) hash else null
        }
}

internal fun computeFileSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    FileInputStream(file).use { input ->
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}
