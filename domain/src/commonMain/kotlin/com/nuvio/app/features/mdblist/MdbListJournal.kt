package com.nuvio.app.features.mdblist

fun applyMdbListJournal(
    snapshot: MdbListSyncSnapshot,
    journal: List<MdbListJournalRecord>
): List<MdbListWatchedRecord> {
    val index = MdbListMediaIndex(snapshot)
    journal.forEach { index.add(it.type, MdbListMedia(it.ids)) }
    val records = snapshot.watched.associateByTo(linkedMapOf()) { record ->
        record.copy(media = index.resolve(record.type, record.media.ids)).key
    }
    journal.sortedBy { mdbListTimestamp(it.actionAt) }.forEach { change ->
        val media = index.resolve(change.type, change.ids)
        val record = MdbListWatchedRecord(
            type = change.type,
            media = media,
            watchedAt = change.watchedAt ?: change.actionAt,
            season = change.season,
            episode = change.episode,
            episodeTmdbId = change.episodeTmdbId,
            episodeTvdbId = change.episodeTvdbId
        )
        if (change.removed) {
            records.remove(record.key)
        } else {
            val previous = records[record.key]
            records[record.key] = record.copy(
                episodeTitle = previous?.episodeTitle,
                episodeTmdbId = record.episodeTmdbId ?: previous?.episodeTmdbId,
                episodeTvdbId = record.episodeTvdbId ?: previous?.episodeTvdbId
            )
        }
    }
    return records.values.toList()
}
