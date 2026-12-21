package com.nuvio.app.features.library

import com.nuvio.app.features.servers.ServerItemRef

const val LOCAL_LIBRARY_LIST_KEY = "local"

val LibraryItem.isServerItem: Boolean
    get() = ServerItemRef.isServerId(id)

fun libraryMembershipWithLocal(
    inLocal: Boolean,
    providerMembership: Map<String, Boolean> = emptyMap(),
): Map<String, Boolean> =
    linkedMapOf<String, Boolean>(LOCAL_LIBRARY_LIST_KEY to inLocal).apply {
        putAll(providerMembership)
    }

fun libraryMembershipWithRemovedList(
    currentMembership: Map<String, Boolean>,
    listKey: String,
): Map<String, Boolean> =
    currentMembership.toMutableMap().apply {
        this[listKey] = false
    }
