package com.nuvio.app.features.library.sync

import com.nuvio.app.features.library.LibraryItem
import com.nuvio.app.features.library.application.LibrarySyncPort

typealias LibrarySyncAdapter = LibrarySyncPort<LibraryItem, LibrarySyncKey>
