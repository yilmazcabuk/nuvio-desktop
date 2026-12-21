package com.nuvio.app.features.player

import androidx.compose.runtime.Composable

@Composable
expect fun rememberExternalPlayerLauncher(
    onResult: (ExternalPlaybackResult?) -> Unit,
): (ExternalPlayerIntentResult.Success) -> Boolean
