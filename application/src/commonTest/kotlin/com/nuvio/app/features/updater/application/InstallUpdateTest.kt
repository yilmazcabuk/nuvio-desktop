package com.nuvio.app.features.updater.application

import com.nuvio.app.features.updater.domain.AppUpdate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class InstallUpdateTest {
    private val installer = Installer()
    private val installation = InstallUpdate(installer)

    @Test
    fun downloadReportsUnknownAndBoundedProgress() = runTest {
        val update = AppUpdate("1.0.0", "Nuvio", "", null, "app.apk", "https://example.test/app.apk", null)
        val progress = mutableListOf<Float?>()
        val path = installation.download(update) { progress += it }.getOrThrow()
        assertEquals("app.apk", path)
        assertEquals(listOf(null, null, 0f, 0.5f, 1f), progress)
    }

    @Test
    fun permissionIsCheckedAgainWhenRetryingInstallation() {
        assertEquals(InstallResult.PermissionRequired, installation.install("app.apk"))
        assertNull(installer.started)
        installer.allowed = true
        assertEquals(InstallResult.Started, installation.install("app.apk"))
        assertEquals("app.apk", installer.started)
    }

    @Test
    fun installationFailureRetainsItsCause() {
        installer.allowed = true
        val failure = IllegalStateException("file missing")
        installer.result = Result.failure(failure)
        assertEquals(InstallResult.Failed(failure), installation.install("app.apk"))
    }

    private class Installer : UpdateInstaller {
        var allowed = false
        var started: String? = null
        var result = Result.success(Unit)

        override suspend fun downloadUpdateAsset(
            assetUrl: String,
            assetName: String,
            onProgress: (Long, Long?) -> Unit,
        ): Result<String> {
            onProgress(1L, null)
            onProgress(1L, 0L)
            onProgress(-1L, 2L)
            onProgress(1L, 2L)
            onProgress(3L, 2L)
            return Result.success(assetName)
        }

        override fun canInstallDownloadedUpdate() = allowed

        override fun installDownloadedUpdate(path: String): Result<Unit> {
            started = path
            return result
        }

        override fun deleteDownloadedUpdate(path: String) = Unit
    }
}
