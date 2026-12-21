package com.nuvio.app.core.network

enum class NetworkCondition {
    Unknown,
    Checking,
    Online,
    NoInternet,
    ServersUnreachable;

    val isOfflineLike: Boolean
        get() = this == NoInternet || this == ServersUnreachable
}

enum class NetworkTarget {
    PrivateServer,
    PublicServer,
    HostedService,
}
