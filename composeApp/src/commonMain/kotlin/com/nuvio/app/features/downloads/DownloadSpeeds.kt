package com.nuvio.app.features.downloads

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember

@Composable
internal fun rememberDownloadSpeeds(items: List<DownloadItem>): Map<String, Long> {
    val tracker = remember { DownloadSpeedTracker(mutableStateMapOf()) }
    LaunchedEffect(items) {
        tracker.update(items)
    }
    return tracker.speeds
}
