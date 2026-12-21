package com.nuvio.app.features.addons

import kotlinx.coroutines.CancellationException

sealed interface AddAddonResult {
    data class Success(val manifest: AddonManifest) : AddAddonResult
    data class TrackingConsentRequired(val manifest: AddonManifest) : AddAddonResult
    data class Error(val message: String) : AddAddonResult
}

enum class InstallationFailure { PrimaryProfileRequired, InvalidUrl, AlreadyInstalled, ManifestUnavailable }

class InstallAddon(
    private val canEdit: () -> Boolean,
    private val normalize: (String) -> String,
    private val installed: (String) -> Boolean,
    private val load: suspend (String) -> AddonManifest,
    private val save: (String, AddonManifest) -> Unit,
    private val message: suspend (InstallationFailure) -> String,
) {
    suspend operator fun invoke(rawUrl: String): AddAddonResult {
        if (!canEdit()) return failure(InstallationFailure.PrimaryProfileRequired)
        val url = try {
            normalize(rawUrl)
        } catch (error: IllegalArgumentException) {
            return failure(InstallationFailure.InvalidUrl, error.message)
        }
        if (installed(url)) return failure(InstallationFailure.AlreadyInstalled)
        val manifest = try {
            load(url)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            return failure(InstallationFailure.ManifestUnavailable, error.message)
        }
        if (manifest.isTrackingAddon) return AddAddonResult.TrackingConsentRequired(manifest)
        return commit(url, manifest)
    }

    suspend fun confirmConsent(manifest: AddonManifest): AddAddonResult =
        commit(manifest.transportUrl, manifest)

    private suspend fun commit(url: String, manifest: AddonManifest): AddAddonResult {
        // Permissions and the installed list can change during the download or consent dialog.
        if (!canEdit()) return failure(InstallationFailure.PrimaryProfileRequired)
        if (installed(url)) return failure(InstallationFailure.AlreadyInstalled)
        save(url, manifest)
        return AddAddonResult.Success(manifest)
    }

    private suspend fun failure(reason: InstallationFailure, detail: String? = null) =
        AddAddonResult.Error(detail ?: message(reason))
}
