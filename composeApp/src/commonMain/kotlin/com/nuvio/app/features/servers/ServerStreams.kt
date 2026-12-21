package com.nuvio.app.features.servers

import org.jetbrains.compose.resources.getString

internal val ServerStreams: FindServerStreams = FindServerStreams(
    servers = ServerRepository,
    matcher = { ServerMatcher.shared },
    failureMessage = { getString(it.message()) },
)
