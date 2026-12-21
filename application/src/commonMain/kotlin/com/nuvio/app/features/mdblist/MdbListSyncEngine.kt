package com.nuvio.app.features.mdblist

import kotlinx.coroutines.CancellationException

interface MdbListSyncRemote {
    suspend fun activities(): MdbListActivities
    suspend fun watched(): List<MdbListWatchedRecord>
    suspend fun journal(since: String): MdbListPage<MdbListJournalRecord>
    suspend fun playback(): List<MdbListPlayback>
    suspend fun dropped(): List<MdbListDroppedRecord>
    suspend fun ratings(): List<MdbListRatingRecord>
}

class MdbListSyncEngine(
    private val remote: MdbListSyncRemote,
    private val now: () -> Long
) {
    suspend fun synchronize(previous: MdbListSyncSnapshot, includeRatings: Boolean = false): MdbListSyncSnapshot {
        val activities = remote.activities()
        val previousActivities = previous.activities
        val full = !previous.isInitialized || previousActivities == null
        val watermark = previous.watermark
        val expired = watermark == null || mdbListJournalExpired(
            mdbListTimestamp(activities.serverTime), mdbListTimestamp(watermark),
        )
        val watched = when {
            full || expired || MdbListSyncBucket.WATCHED in previous.invalidatedBuckets -> remote.watched()
            activities.watchedChanged(previousActivities) -> {
                val journal = remote.journal(watermark)
                if (journal.requiresFullSync) remote.watched()
                else applyMdbListJournal(previous, journal.items)
            }
            else -> previous.watched
        }
        val playback = if (full || expired || MdbListSyncBucket.PLAYBACK in previous.invalidatedBuckets ||
            activities.playbackChanged(previousActivities)) {
            remote.playback()
        } else previous.playback
        val dropped = if (full || expired || MdbListSyncBucket.DROPPED in previous.invalidatedBuckets ||
            activities.droppedChanged(previousActivities)) {
            remote.dropped()
        } else previous.dropped
        val ratings = when {
            !includeRatings -> null
            previous.ratings == null || full || expired || MdbListSyncBucket.RATINGS in previous.invalidatedBuckets ||
                activities.ratingsChanged(previousActivities) -> try {
                remote.ratings()
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                previous.ratings
            }
            else -> previous.ratings
        }
        val next = previous.copy(
            watched = watched,
            playback = playback,
            dropped = dropped,
            ratings = ratings,
            activities = activities,
            watermark = activities.serverTime,
            checkedAtEpochMs = now(),
            isInitialized = true,
            invalidatedBuckets = emptySet()
        )
        return if (watched === previous.watched && playback === previous.playback) next else next.normalizeMedia()
    }
}
