package com.nuvio.app.features.tracking

enum class TrackingLibraryTabKind {
    WATCHLIST,
    PERSONAL,
    STATUS,
    EXTERNAL,
}

data class TrackingLibraryTab(
    val key: String,
    val title: String,
    val providerId: TrackingProviderId?,
    val kind: TrackingLibraryTabKind,
    val selectionGroup: String? = null,
    val supportedContentTypes: Set<String>? = null,
    val isMembershipDestination: Boolean = true,
    val description: String? = null,
    val privacy: LibraryListPrivacy? = null,
)

fun TrackingLibraryTab.supportsContentType(contentType: String): Boolean =
    supportedContentTypes == null || supportedContentTypes.any { supported ->
        supported.equals(contentType, ignoreCase = true)
    }

fun TrackingLibraryTab.membershipTitle(): String =
    providerId?.let { "${it.displayName} · $title" } ?: title

fun trackingMembershipDestinations(
    tabs: List<TrackingLibraryTab>,
): List<TrackingLibraryTab> = tabs.filter(TrackingLibraryTab::isMembershipDestination)

fun toggleTrackingLibraryMembership(
    tabs: List<TrackingLibraryTab>,
    membership: Map<String, Boolean>,
    key: String,
): Map<String, Boolean> {
    val target = tabs.firstOrNull { tab -> tab.key == key } ?: return membership
    val selecting = membership[key] != true
    return membership.toMutableMap().apply {
        if (selecting && target.selectionGroup != null) {
            tabs.filter { tab ->
                tab.providerId == target.providerId && tab.selectionGroup == target.selectionGroup
            }.forEach { tab -> this[tab.key] = false }
        }
        this[key] = selecting
    }
}

/** Why a provider refresh was requested. Providers own the matching cache policy. */
enum class TrackingRefreshIntent {
    /** Lifecycle, startup, reconnect, or other application-driven refresh. */
    AUTOMATIC,

    /** An explicit user action, such as Sync now or pull-to-refresh. */
    USER_INITIATED,

    /** A successful write or authentication change made the local snapshot stale. */
    INVALIDATED,
}
