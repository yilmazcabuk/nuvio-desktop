package com.nuvio.app.features.updater.application

import com.nuvio.app.features.updater.domain.AppUpdate
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

interface UpdateInstaller {
    suspend fun downloadUpdateAsset(
        assetUrl: String,
        assetName: String,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit,
    ): Result<String>

    fun canInstallDownloadedUpdate(): Boolean
    fun installDownloadedUpdate(path: String): Result<Unit>
    fun deleteDownloadedUpdate(path: String)
}

sealed interface InstallResult {
    data object Started : InstallResult
    data object PermissionRequired : InstallResult
    data class Failed(val cause: Throwable) : InstallResult
}

class InstallUpdate(private val installer: UpdateInstaller) {
    suspend fun download(update: AppUpdate, onProgress: (Float?) -> Unit): Result<String> {
        val context = currentCoroutineContext()
        val result = installer.downloadUpdateAsset(update.assetUrl, update.assetName) { bytes, total ->
            context.ensureActive()
            val progress = total?.takeIf { it > 0L }?.let { (bytes.toFloat() / it).coerceIn(0f, 1f) }
            onProgress(progress)
        }
        context.ensureActive()
        return result
    }

    fun install(path: String): InstallResult {
        if (!installer.canInstallDownloadedUpdate()) return InstallResult.PermissionRequired
        val failure = installer.installDownloadedUpdate(path).exceptionOrNull()
        return if (failure == null) InstallResult.Started else InstallResult.Failed(failure)
    }

    fun discard(path: String) = installer.deleteDownloadedUpdate(path)
}
