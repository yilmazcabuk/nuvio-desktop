package com.nuvio.app.features.p2p

const val MaxDesktopP2pMemoryStorageBytes = 2L * 1024L * 1024L * 1024L

fun desktopP2pMemoryStorageCapacityBytes(totalMemoryBytes: Long): Long =
    (totalMemoryBytes / 8).coerceIn(MinP2pMemoryStorageBytes, MaxDesktopP2pMemoryStorageBytes)
