package com.nuvio.app.features.addons

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

data class AddonCatalogState(
    val addons: List<ManagedAddon> = emptyList(),
)

class ManageAddons(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<AddonCatalogState>,
    private val canEdit: () -> Boolean,
    private val load: suspend (String, Boolean) -> AddonManifest,
    private val unavailable: suspend () -> String,
    private val persist: () -> Unit,
    private val push: () -> Unit,
) {
    private val activeRefreshJobs = AddonRefreshJobs()

    fun cancelAll() = activeRefreshJobs.cancelAll()

    fun restore(subscriptions: List<AddonSubscription>, save: Boolean) {
        val existing = state.value.addons
        val previousUrls = existing.mapTo(mutableSetOf(), ManagedAddon::manifestUrl)
        val pending = existing.mergeSubscriptions(subscriptions)
        state.value = AddonCatalogState(pending)
        if (save) persist()
        pending.forEach { addon ->
            if (addon.enabled && (addon.manifestUrl !in previousUrls || (addon.manifest == null && !addon.isRefreshing))) {
                refreshAddon(addon.manifestUrl)
            }
        }
    }

    suspend fun awaitManifestsLoaded() {
        if (state.value.addons.isEmpty()) return
        state.first { state ->
            state.addons.isEmpty() ||
                state.addons.any { it.manifest != null } ||
                state.addons.none { it.isRefreshing }
        }
    }

    fun installManifest(manifestUrl: String, manifest: AddonManifest) {
        state.update { current ->
            current.copy(
                addons = current.addons + ManagedAddon(
                    manifestUrl = manifestUrl,
                    manifest = manifest,
                    isRefreshing = false,
                    errorMessage = null,
                ),
            )
        }
        persist()
        push()
    }

    fun removeAddon(manifestUrl: String) {
        if (!canEdit()) return
        var changed = false
        state.update { current ->
            val updatedAddons = current.addons.filterNot { it.manifestUrl == manifestUrl }
            changed = updatedAddons.size != current.addons.size
            if (changed) current.copy(addons = updatedAddons) else current
        }
        if (!changed) return
        persist()
        push()
    }

    fun moveAddon(fromIndex: Int, toIndex: Int): Boolean {
        if (!canEdit()) return false
        var changed = false
        state.update { current ->
            val addons = current.addons
            if (
                fromIndex !in addons.indices ||
                toIndex !in addons.indices ||
                fromIndex == toIndex
            ) {
                return@update current
            }

            val reordered = addons.toMutableList()
            val movingAddon = reordered.removeAt(fromIndex)
            reordered.add(toIndex, movingAddon)
            changed = true
            current.copy(addons = reordered)
        }
        if (!changed) return false
        persist()
        push()
        return true
    }

    fun setAddonEnabled(manifestUrl: String, enabled: Boolean) {
        if (!canEdit()) return
        var shouldRefresh = false
        var changed = false
        state.update { current ->
            current.copy(
                addons = current.addons.map { addon ->
                    if (addon.manifestUrl != manifestUrl || addon.enabled == enabled) {
                        addon
                    } else {
                        changed = true
                        shouldRefresh = enabled && addon.manifest == null && !addon.isRefreshing
                        addon.copy(enabled = enabled)
                    }
                },
            )
        }
        if (!changed) return
        persist()
        push()
        if (shouldRefresh) {
            refreshAddon(manifestUrl)
        }
    }

    fun refreshAll() {
        state.value.addons.filter { it.enabled }.distinctBy { it.manifestUrl }.forEach { addon ->
            refreshAddon(
                manifestUrl = addon.manifestUrl,
                forceRefresh = true,
            )
        }
    }

    fun refreshAddon(
        manifestUrl: String,
        forceRefresh: Boolean = false,
    ) {
        val refreshJob = scope.launch(start = CoroutineStart.LAZY) {
            val context = currentCoroutineContext()
            val job = context.job
            markRefreshing(manifestUrl, job)
            val result = runCatching { load(manifestUrl, forceRefresh) }
            val failure = result.exceptionOrNull()?.let { it.message ?: unavailable() }

            context.ensureActive()
            state.update { current ->
                if (!activeRefreshJobs.isCurrent(manifestUrl, job)) return@update current
                current.copy(
                    addons = current.addons.map { addon ->
                        if (addon.manifestUrl != manifestUrl) {
                            addon
                        } else {
                            result.fold(
                                onSuccess = { manifest ->
                                    addon.copy(
                                        manifest = manifest,
                                        isRefreshing = false,
                                        errorMessage = null,
                                    )
                                },
                                onFailure = {
                                    addon.copy(
                                        isRefreshing = false,
                                        errorMessage = failure,
                                    )
                                },
                            )
                        }
                    },
                )
            }
        }
        activeRefreshJobs.start(manifestUrl, refreshJob)
    }

    private fun markRefreshing(manifestUrl: String, job: Job) {
        state.update { current ->
            if (!activeRefreshJobs.isCurrent(manifestUrl, job)) return@update current
            current.copy(
                addons = current.addons.map { addon ->
                    if (addon.manifestUrl == manifestUrl) {
                        addon.copy(
                            isRefreshing = true,
                            errorMessage = null,
                        )
                    } else {
                        addon
                    }
                },
            )
        }
    }
}
