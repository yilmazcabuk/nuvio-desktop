package com.nuvio.app.features.library

fun interface LibraryMembershipLookup {
    fun contains(itemId: String, itemType: String): Boolean

    companion object {
        val NONE = LibraryMembershipLookup { _, _ -> false }
    }
}
