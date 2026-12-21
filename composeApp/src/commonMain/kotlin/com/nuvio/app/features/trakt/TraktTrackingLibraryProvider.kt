package com.nuvio.app.features.trakt

import com.nuvio.app.features.tracking.TrackingLibraryProvider

object TraktTrackingLibraryProvider : TrackingLibraryProvider by TraktLibraryProvider(TraktLibraryRepository.session)
