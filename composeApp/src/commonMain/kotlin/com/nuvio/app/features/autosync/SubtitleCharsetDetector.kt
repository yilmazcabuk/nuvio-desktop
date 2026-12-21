package com.nuvio.app.features.autosync

internal val SubtitleCharsetDetector = SubtitleCharsetDetection(::autoSyncIsCharsetSupported, ::autoSyncDecodeBytes)
