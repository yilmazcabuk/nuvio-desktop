package com.nuvio.app.features.simkl

import kotlinx.coroutines.runBlocking
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.library_status_completed
import nuvio.composeapp.generated.resources.library_status_dropped
import nuvio.composeapp.generated.resources.library_status_on_hold
import nuvio.composeapp.generated.resources.library_status_plan_to_watch
import nuvio.composeapp.generated.resources.library_status_watching
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

private val SimklLibraryStatusDefinition.titleResource: StringResource
    get() = when (status) {
        SimklListStatus.WATCHING -> Res.string.library_status_watching
        SimklListStatus.PLAN_TO_WATCH -> Res.string.library_status_plan_to_watch
        SimklListStatus.ON_HOLD -> Res.string.library_status_on_hold
        SimklListStatus.COMPLETED -> Res.string.library_status_completed
        SimklListStatus.DROPPED -> Res.string.library_status_dropped
    }

internal fun SimklLibraryStatusDefinition.localizedTitle(): String =
    runCatching { runBlocking { getString(titleResource) } }.getOrDefault(title)
