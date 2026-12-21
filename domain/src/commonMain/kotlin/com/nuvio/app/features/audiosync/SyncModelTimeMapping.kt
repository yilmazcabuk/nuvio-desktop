package com.nuvio.app.features.audiosync

import com.nuvio.app.features.autosync.SubtitleTimeMapping

class SyncModelTimeMapping(private val model: SubtitleSyncModel) : SubtitleTimeMapping {
    override fun mapStartMs(originalMs: Long): Long =
        model.mediaTimeUs(originalMs * 1_000L)?.let { (it / 1_000L).coerceAtLeast(0L) } ?: CUT_LINE_MS

    override fun mapEndMs(originalMs: Long): Long =
        model.mediaTimeUs(originalMs * 1_000L)?.let { (it / 1_000L).coerceAtLeast(0L) } ?: (CUT_LINE_MS + 1L)

    private companion object {
        const val CUT_LINE_MS = 0L
    }
}
