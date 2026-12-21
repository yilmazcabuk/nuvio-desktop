package com.nuvio.app.features.mdblist

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Keep persisted field names and defaults independent of domain models. */
internal object MdbListSnapshotCodec {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    fun decode(payload: String): MdbListSyncSnapshot =
        json.decodeFromString<StoredSyncSnapshot>(payload).toDomain()

    fun encode(snapshot: MdbListSyncSnapshot): String =
        json.encodeToString(StoredSyncSnapshot.serializer(), snapshot.toWire())
}

@Serializable
private data class StoredIds(
    val imdb: String? = null,
    val tmdb: Long? = null,
    val tvdb: Long? = null,
    val trakt: Long? = null,
    val mdblist: String? = null
)

private fun StoredIds.toDomain() = MdbListIds(
    imdb = imdb,
    tmdb = tmdb,
    tvdb = tvdb,
    trakt = trakt,
    mdblist = mdblist,
)

private fun MdbListIds.toWire() = StoredIds(
    imdb = imdb,
    tmdb = tmdb,
    tvdb = tvdb,
    trakt = trakt,
    mdblist = mdblist,
)

@Serializable
private data class StoredMedia(
    val ids: StoredIds,
    val title: String? = null,
    val year: Int? = null,
    val poster: String? = null,
    val backdrop: String? = null,
    val runtimeMinutes: Int? = null
)

private fun StoredMedia.toDomain() = MdbListMedia(
    ids = ids.toDomain(),
    title = title,
    year = year,
    poster = poster,
    backdrop = backdrop,
    runtimeMinutes = runtimeMinutes,
)

private fun MdbListMedia.toWire() = StoredMedia(
    ids = ids.toWire(),
    title = title,
    year = year,
    poster = poster,
    backdrop = backdrop,
    runtimeMinutes = runtimeMinutes,
)

@Serializable
private data class StoredWatchedRecord(
    val type: String,
    val media: StoredMedia,
    val watchedAt: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val episodeTmdbId: Long? = null,
    val episodeTvdbId: Long? = null
)

private fun StoredWatchedRecord.toDomain() = MdbListWatchedRecord(
    type = MdbListItemType.valueOf(type),
    media = media.toDomain(),
    watchedAt = watchedAt,
    season = season,
    episode = episode,
    episodeTitle = episodeTitle,
    episodeTmdbId = episodeTmdbId,
    episodeTvdbId = episodeTvdbId,
)

private fun MdbListWatchedRecord.toWire() = StoredWatchedRecord(
    type = type.name,
    media = media.toWire(),
    watchedAt = watchedAt,
    season = season,
    episode = episode,
    episodeTitle = episodeTitle,
    episodeTmdbId = episodeTmdbId,
    episodeTvdbId = episodeTvdbId,
)

@Serializable
private data class StoredPlayback(
    val id: Long?,
    val type: String,
    val media: StoredMedia,
    val progress: Float,
    val updatedAt: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTitle: String? = null,
    val episodeTmdbId: Long? = null,
    val episodeTvdbId: Long? = null,
    val runtimeMinutes: Int? = null
)

private fun StoredPlayback.toDomain() = MdbListPlayback(
    id = id,
    type = MdbListItemType.valueOf(type),
    media = media.toDomain(),
    progress = progress,
    updatedAt = updatedAt,
    season = season,
    episode = episode,
    episodeTitle = episodeTitle,
    episodeTmdbId = episodeTmdbId,
    episodeTvdbId = episodeTvdbId,
    runtimeMinutes = runtimeMinutes,
)

private fun MdbListPlayback.toWire() = StoredPlayback(
    id = id,
    type = type.name,
    media = media.toWire(),
    progress = progress,
    updatedAt = updatedAt,
    season = season,
    episode = episode,
    episodeTitle = episodeTitle,
    episodeTmdbId = episodeTmdbId,
    episodeTvdbId = episodeTvdbId,
    runtimeMinutes = runtimeMinutes,
)

@Serializable
private data class StoredRatingRecord(
    val type: String,
    val media: StoredMedia,
    val rating: Double,
    val ratedAt: String,
    val season: Int? = null,
    val episode: Int? = null,
    val episodeTmdbId: Long? = null,
    val episodeTvdbId: Long? = null
)

private fun StoredRatingRecord.toDomain() = MdbListRatingRecord(
    type = MdbListItemType.valueOf(type),
    media = media.toDomain(),
    rating = rating,
    ratedAt = ratedAt,
    season = season,
    episode = episode,
    episodeTmdbId = episodeTmdbId,
    episodeTvdbId = episodeTvdbId,
)

private fun MdbListRatingRecord.toWire() = StoredRatingRecord(
    type = type.name,
    media = media.toWire(),
    rating = rating,
    ratedAt = ratedAt,
    season = season,
    episode = episode,
    episodeTmdbId = episodeTmdbId,
    episodeTvdbId = episodeTvdbId,
)

@Serializable
private data class StoredDroppedRecord(
    val ids: StoredIds,
    val season: Int? = null
)

private fun StoredDroppedRecord.toDomain() = MdbListDroppedRecord(
    ids = ids.toDomain(),
    season = season,
)

private fun MdbListDroppedRecord.toWire() = StoredDroppedRecord(
    ids = ids.toWire(),
    season = season,
)

@Serializable
private data class StoredActivities(
    val values: Map<String, String?>,
    val serverTime: String,
)

private fun StoredActivities.toDomain() = MdbListActivities(
    values = values,
    serverTime = serverTime,
)

private fun MdbListActivities.toWire() = StoredActivities(
    values = values,
    serverTime = serverTime,
)

@Serializable
private data class StoredSyncSnapshot(
    val accountId: Long,
    val watched: List<StoredWatchedRecord> = emptyList(),
    val playback: List<StoredPlayback> = emptyList(),
    val dropped: List<StoredDroppedRecord> = emptyList(),
    val activities: StoredActivities? = null,
    val watermark: String? = null,
    val checkedAtEpochMs: Long? = null,
    val isInitialized: Boolean = false,
    val invalidatedBuckets: Set<String> = emptySet(),
    val library: StoredLibrarySnapshot? = null,
    val ratings: List<StoredRatingRecord>? = null
)

private fun StoredSyncSnapshot.toDomain() = MdbListSyncSnapshot(
    accountId = accountId,
    watched = watched.map { it.toDomain() },
    playback = playback.map { it.toDomain() },
    dropped = dropped.map { it.toDomain() },
    activities = activities?.toDomain(),
    watermark = watermark,
    checkedAtEpochMs = checkedAtEpochMs,
    isInitialized = isInitialized,
    invalidatedBuckets = invalidatedBuckets.mapTo(linkedSetOf()) { MdbListSyncBucket.valueOf(it) },
    library = library?.toDomain(),
    ratings = ratings?.map { it.toDomain() },
)

private fun MdbListSyncSnapshot.toWire() = StoredSyncSnapshot(
    accountId = accountId,
    watched = watched.map { it.toWire() },
    playback = playback.map { it.toWire() },
    dropped = dropped.map { it.toWire() },
    activities = activities?.toWire(),
    watermark = watermark,
    checkedAtEpochMs = checkedAtEpochMs,
    isInitialized = isInitialized,
    invalidatedBuckets = invalidatedBuckets.mapTo(linkedSetOf()) { it.name },
    library = library?.toWire(),
    ratings = ratings?.map { it.toWire() },
)

@Serializable
private data class StoredLibraryList(
    val id: Long,
    val name: String,
    val private: Boolean,
    val description: String? = null,
    val mediaType: String? = null,
    val updatedAt: String? = null
)

private fun StoredLibraryList.toDomain() = MdbListLibraryList(
    id = id,
    name = name,
    private = private,
    description = description,
    mediaType = mediaType?.let(MdbListItemType::valueOf),
    updatedAt = updatedAt,
)

private fun MdbListLibraryList.toWire() = StoredLibraryList(
    id = id,
    name = name,
    private = private,
    description = description,
    mediaType = mediaType?.name,
    updatedAt = updatedAt,
)

@Serializable
private data class StoredDynamicList(
    val id: Long,
    val name: String,
    val description: String? = null,
    val mediaType: String? = null,
    val updatedAt: String? = null
)

private fun StoredDynamicList.toDomain() = MdbListDynamicList(
    id = id,
    name = name,
    description = description,
    mediaType = mediaType?.let(MdbListItemType::valueOf),
    updatedAt = updatedAt,
)

private fun MdbListDynamicList.toWire() = StoredDynamicList(
    id = id,
    name = name,
    description = description,
    mediaType = mediaType?.name,
    updatedAt = updatedAt,
)

@Serializable
private data class StoredExternalList(
    val id: Long,
    val name: String,
    val source: String? = null,
    val mediaType: String? = null,
    val updatedAt: String? = null
)

private fun StoredExternalList.toDomain() = MdbListExternalList(
    id = id,
    name = name,
    source = source,
    mediaType = mediaType?.let(MdbListItemType::valueOf),
    updatedAt = updatedAt,
)

private fun MdbListExternalList.toWire() = StoredExternalList(
    id = id,
    name = name,
    source = source,
    mediaType = mediaType?.name,
    updatedAt = updatedAt,
)

@Serializable
private data class StoredLikedList(
    val id: Long,
    val name: String,
    val description: String? = null,
    val mediaType: String? = null,
    val updatedAt: String? = null
)

private fun StoredLikedList.toDomain() = MdbListLikedList(
    id = id,
    name = name,
    description = description,
    mediaType = mediaType?.let(MdbListItemType::valueOf),
    updatedAt = updatedAt,
)

private fun MdbListLikedList.toWire() = StoredLikedList(
    id = id,
    name = name,
    description = description,
    mediaType = mediaType?.name,
    updatedAt = updatedAt,
)

@Serializable
private data class StoredLibraryItem(
    val type: String,
    val media: StoredMedia,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val listedAt: Long = 0,
    val rank: Int? = null,
    val releaseDate: String? = null
)

private fun StoredLibraryItem.toDomain() = MdbListLibraryItem(
    type = MdbListItemType.valueOf(type),
    media = media.toDomain(),
    description = description,
    genres = genres,
    listedAt = listedAt,
    rank = rank,
    releaseDate = releaseDate,
)

private fun MdbListLibraryItem.toWire() = StoredLibraryItem(
    type = type.name,
    media = media.toWire(),
    description = description,
    genres = genres,
    listedAt = listedAt,
    rank = rank,
    releaseDate = releaseDate,
)

@Serializable
private data class StoredLibraryOrderItem(
    val type: String,
    val ids: StoredIds
)

private fun StoredLibraryOrderItem.toDomain() = MdbListLibraryOrderItem(
    type = MdbListItemType.valueOf(type),
    ids = ids.toDomain(),
)

private fun MdbListLibraryOrderItem.toWire() = StoredLibraryOrderItem(
    type = type.name,
    ids = ids.toWire(),
)

@Serializable
private data class StoredLibrarySnapshot(
    val lists: List<StoredLibraryList> = emptyList(),
    val itemsByList: Map<String, List<StoredLibraryItem>> = emptyMap(),
    val checkedAtEpochMs: Long? = null,
    val invalidated: Boolean = false,
    val addedOrders: Map<String, Map<String, List<StoredLibraryOrderItem>>> = emptyMap(),
    val externalLists: List<StoredExternalList> = emptyList(),
    val hiddenListKeys: Set<String> = emptySet(),
    val itemsOrder: Int = 0,
    val dynamicLists: List<StoredDynamicList> = emptyList(),
    val likedLists: List<StoredLikedList> = emptyList()
)

private fun StoredLibrarySnapshot.toDomain() = MdbListLibrarySnapshot(
    lists = lists.map { it.toDomain() },
    itemsByList = itemsByList.mapValues { (_, items) -> items.map { it.toDomain() } },
    checkedAtEpochMs = checkedAtEpochMs,
    invalidated = invalidated,
    addedOrders = addedOrders.mapValues { (_, byType) ->
        byType.mapValues { (_, items) -> items.map { it.toDomain() } }
    },
    externalLists = externalLists.map { it.toDomain() },
    hiddenListKeys = hiddenListKeys,
    itemsOrder = itemsOrder,
    dynamicLists = dynamicLists.map { it.toDomain() },
    likedLists = likedLists.map { it.toDomain() },
)

private fun MdbListLibrarySnapshot.toWire() = StoredLibrarySnapshot(
    lists = lists.map { it.toWire() },
    itemsByList = itemsByList.mapValues { (_, items) -> items.map { it.toWire() } },
    checkedAtEpochMs = checkedAtEpochMs,
    invalidated = invalidated,
    addedOrders = addedOrders.mapValues { (_, byType) ->
        byType.mapValues { (_, items) -> items.map { it.toWire() } }
    },
    externalLists = externalLists.map { it.toWire() },
    hiddenListKeys = hiddenListKeys,
    itemsOrder = itemsOrder,
    dynamicLists = dynamicLists.map { it.toWire() },
    likedLists = likedLists.map { it.toWire() },
)
