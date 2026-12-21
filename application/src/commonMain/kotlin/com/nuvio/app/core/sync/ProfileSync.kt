package com.nuvio.app.core.sync

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ProfileSyncOperations(
    val pullAddons: suspend (Int) -> Unit,
    val pullPlugins: suspend (Int) -> Unit,
    val pullProfileSettings: suspend (Int) -> Unit,
    val syncProviderCredentials: suspend (Int) -> Unit,
    val pullLibrary: suspend (Int) -> Unit,
    val refreshActiveWatchSource: suspend (Int) -> Unit,
    val pullCollections: suspend (Int) -> Unit,
    val pullHomeCatalogSettings: suspend (Int) -> Unit,
    val syncMediaServers: suspend (Int) -> Unit = {},
)

data class ProfileActivitySyncOperations(
    val pullLibrary: suspend (Int) -> Unit,
    val pullWatchActivity: suspend (Int) -> Unit,
)

private class ProfileSyncRun(
    private val profileId: Int,
    private val onFailure: (ProfileSyncStep, Throwable) -> Unit,
) {
    private val failedSteps = MutableStateFlow(emptySet<ProfileSyncStep>())

    suspend fun step(step: ProfileSyncStep, operation: suspend (Int) -> Unit) {
        try {
            operation(profileId)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            failedSteps.update { it + step }
            onFailure(step, error)
        }
    }

    fun result() = ProfileSyncResult(failedSteps.value)
}

suspend fun runOrderedProfileSync(
    profileId: Int,
    pluginsEnabled: Boolean,
    operations: ProfileSyncOperations,
    onFailure: (ProfileSyncStep, Throwable) -> Unit = { _, _ -> },
): ProfileSyncResult {
    val run = ProfileSyncRun(profileId, onFailure)
    run.step(ProfileSyncStep.ProfileSettings, operations.pullProfileSettings)
    run.step(ProfileSyncStep.ProviderCredentials, operations.syncProviderCredentials)
    run.step(ProfileSyncStep.Addons, operations.pullAddons)
    if (pluginsEnabled) {
        run.step(ProfileSyncStep.Plugins, operations.pullPlugins)
    }

    coroutineScope {
        launch {
            run.step(ProfileSyncStep.Library, operations.pullLibrary)
        }
        launch {
            run.step(ProfileSyncStep.ActiveWatchSource, operations.refreshActiveWatchSource)
        }
        launch {
            run.step(ProfileSyncStep.Collections, operations.pullCollections)
        }
        launch {
            run.step(ProfileSyncStep.HomeCatalogSettings, operations.pullHomeCatalogSettings)
        }
        launch {
            run.step(ProfileSyncStep.MediaServers, operations.syncMediaServers)
        }
    }
    return run.result()
}

suspend fun runActivityProfileSync(
    profileId: Int,
    pullLibrary: Boolean = true,
    pullWatchActivity: Boolean = true,
    operations: ProfileActivitySyncOperations,
    onFailure: (ProfileSyncStep, Throwable) -> Unit = { _, _ -> },
): ProfileSyncResult {
    val run = ProfileSyncRun(profileId, onFailure)
    coroutineScope {
        if (pullLibrary) {
            launch {
                run.step(ProfileSyncStep.Library, operations.pullLibrary)
            }
        }
        if (pullWatchActivity) {
            launch {
                run.step(ProfileSyncStep.ActiveWatchSource, operations.pullWatchActivity)
            }
        }
    }
    return run.result()
}

enum class ProfileSyncRequestResult {
    Started,
    Coalesced,
    Replaced,
}

enum class ProfileSyncRequestKind {
    Activity,
    Full,
}

class ProfileSyncRequestGate {
    private class Request(val profileId: Int, val kind: ProfileSyncRequestKind, val job: Job)
    private val current = MutableStateFlow<Request?>(null)

    fun launch(
        scope: CoroutineScope,
        profileId: Int,
        kind: ProfileSyncRequestKind = ProfileSyncRequestKind.Full,
        block: suspend () -> Unit,
    ): ProfileSyncRequestResult {
        while (true) {
            val previous = current.value
            val active = previous?.takeUnless { it.job.isCompleted }
            if (active?.profileId == profileId &&
                (active.kind == ProfileSyncRequestKind.Full || kind == ProfileSyncRequestKind.Activity)
            ) {
                return ProfileSyncRequestResult.Coalesced
            }

            val job = scope.launch(start = CoroutineStart.LAZY) { block() }
            val request = Request(profileId, kind, job)
            if (!current.compareAndSet(previous, request)) {
                job.cancel()
                continue
            }
            job.invokeOnCompletion { current.compareAndSet(request, null) }
            active?.job?.cancel()
            job.start()
            return if (active == null) ProfileSyncRequestResult.Started else ProfileSyncRequestResult.Replaced
        }
    }

    fun cancel() {
        current.getAndUpdate { null }?.job?.cancel()
    }
}
