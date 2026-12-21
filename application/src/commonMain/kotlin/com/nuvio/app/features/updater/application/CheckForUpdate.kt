package com.nuvio.app.features.updater.application

import com.nuvio.app.features.updater.domain.AppUpdate
import com.nuvio.app.features.updater.domain.AppUpdateAssetSelector
import com.nuvio.app.features.updater.domain.ReleaseSelector
import com.nuvio.app.features.updater.domain.UpdateChannel
import com.nuvio.app.features.updater.domain.UpdateRelease
import com.nuvio.app.features.updater.domain.VersionUtils
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

fun interface UpdateReleaseSource {
    suspend fun releases(channel: UpdateChannel): List<UpdateRelease>
}

sealed interface UpdateCheck {
    data class Available(val update: AppUpdate, val shouldNotify: Boolean) : UpdateCheck
    data class UpToDate(val waitingForStable: Boolean) : UpdateCheck
    data class Failed(val cause: Throwable) : UpdateCheck
}

class CheckForUpdate(
    private val source: UpdateReleaseSource,
    private val selector: AppUpdateAssetSelector,
    private val installedVersion: String,
) {
    suspend operator fun invoke(channel: UpdateChannel, ignoredTag: String?, force: Boolean): UpdateCheck {
        val releases = try {
            source.releases(channel)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            currentCoroutineContext().ensureActive()
            return UpdateCheck.Failed(failure)
        }
        currentCoroutineContext().ensureActive()
        val update = ReleaseSelector.selectUpdate(releases, channel, selector)
        return if (update != null && channel.isNewer(update.tag, installedVersion)) {
            UpdateCheck.Available(update, shouldNotify = force || ignoredTag != update.tag)
        } else {
            UpdateCheck.UpToDate(
                waitingForStable = channel == UpdateChannel.STABLE && VersionUtils.isPrerelease(installedVersion),
            )
        }
    }
}
