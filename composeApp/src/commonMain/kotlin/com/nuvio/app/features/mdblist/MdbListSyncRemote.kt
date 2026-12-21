package com.nuvio.app.features.mdblist

interface MdbListSyncRemote {
    suspend fun activities(): MdbListActivities
    suspend fun watched(): List<MdbListWatchedRecord>
    suspend fun journal(since: String): MdbListPage<MdbListJournalRecord>
    suspend fun playback(): List<MdbListPlayback>
    suspend fun dropped(): List<MdbListDroppedRecord>
    suspend fun ratings(): List<MdbListRatingRecord>
}

class MdbListHttpSyncRemote(
    private val api: MdbListApiClient,
    private val scope: MdbListAuthScope
) : MdbListSyncRemote {
    override suspend fun activities(): MdbListActivities =
        decodeMdbListActivities(api.get("/sync/last_activities", scope = scope).body)

    override suspend fun watched(): List<MdbListWatchedRecord> = pages(
        "/sync/watched", mapOf("append_to_response" to "poster"), ::decodeMdbListWatched
    ).items

    override suspend fun journal(since: String): MdbListPage<MdbListJournalRecord> =
        pages("/sync/journal", mapOf("since" to since), ::decodeMdbListJournal)

    override suspend fun playback(): List<MdbListPlayback> =
        decodeMdbListPlayback(api.get("/sync/playback", scope = scope).body)

    override suspend fun dropped(): List<MdbListDroppedRecord> =
        pages("/sync/dropped") { decodeMdbListDropped(it, seasons = false) }.items +
            pages("/sync/seasons/dropped") { decodeMdbListDropped(it, seasons = true) }.items

    override suspend fun ratings(): List<MdbListRatingRecord> =
        pages("/sync/ratings", decode = ::decodeMdbListUserRatings).items

    private suspend fun <T> pages(
        path: String,
        initialQuery: Map<String, String> = emptyMap(),
        decode: (String) -> MdbListPage<T>
    ): MdbListPage<T> = readMdbListPages(journal = path == "/sync/journal") { position ->
        val query = buildMap {
            putAll(initialQuery)
            put("limit", "1000")
            position.cursor?.let { cursor ->
                remove("since")
                put("cursor", cursor)
            }
            position.offset?.let { put("offset", it.toString()) }
        }
        val response = api.get(
            path, query, scope,
            acceptedStatuses = if (path == "/sync/journal") setOf(409) else emptySet()
        )
        val page = decode(response.body)
        if (!page.requiresFullSync && response.status == 409) {
            throw MdbListApiException(response.status, response.errorCode())
        }
        page
    }
}
