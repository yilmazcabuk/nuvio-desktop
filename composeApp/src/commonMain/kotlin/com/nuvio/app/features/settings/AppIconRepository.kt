package com.nuvio.app.features.settings

import com.nuvio.app.core.sync.AppForegroundMonitor
import com.nuvio.app.core.sync.AppVisibility
import com.nuvio.app.features.membership.MemberAccessRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal object AppIconRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val change = ChangeAppIcon(
        activate = { AppIconPlatform.activateIcon(it) },
        save = AppIconPlatform::saveSelectedIconKey,
    )
    val state = change.state
    private var hasLoaded = false

    fun ensureLoaded() {
        if (hasLoaded) return
        hasLoaded = true
        change.restore(AppIconPlatform.loadSelectedIconKey(), AppIconPlatform::currentIconName)
        scope.launch {
            change.observeAccess(MemberAccessRepository.verifiedAccess) {
                if (AppIconPlatform.requiresCloseConfirmation) {
                    AppForegroundMonitor.events().first { it == AppVisibility.Background }
                }
            }
        }
    }

    suspend fun select(icon: AppIconOption) {
        ensureLoaded()
        change.select(icon)
    }

    fun clearFailure() = change.clearFailure()
}
