package com.nuvio.app.features.library

import com.nuvio.app.features.tracking.TrackingLibrarySorter
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.providerId

internal fun LibrarySourceMode.librarySorter(): TrackingLibrarySorter? =
    providerId?.let(TrackingProviderRegistry::libraryProvider)?.listSorter
