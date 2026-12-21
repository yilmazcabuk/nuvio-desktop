package com.nuvio.app.features.shuffle

import com.nuvio.app.features.profiles.ProfileRepository
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class StoredShuffleSettings(val enabled: Boolean = false, val includeWatched: Boolean = false)

@Serializable
private data class StoredShuffleProfile(
    val available: Boolean = false,
    val shows: Map<String, StoredShuffleSettings> = emptyMap(),
)

private val shuffleJson = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
}

internal val EpisodeShuffleRepository: ManageEpisodeShuffle = ManageEpisodeShuffle(
    shuffle = EpisodeShuffle(),
    activeProfile = { ProfileRepository.activeProfileId },
    load = { profileId ->
        EpisodeShuffleStorage.load(profileId)?.let { raw ->
            val saved = shuffleJson.decodeFromString<StoredShuffleProfile>(raw)
            EpisodeShuffleProfile(
                saved.available,
                saved.shows.mapValues { (_, settings) -> EpisodeShuffleSettings(settings.enabled, settings.includeWatched) },
            )
        }
    },
    store = { profileId, profile ->
        val stored = StoredShuffleProfile(
            profile.available,
            profile.shows.mapValues { (_, settings) -> StoredShuffleSettings(settings.enabled, settings.includeWatched) },
        )
        EpisodeShuffleStorage.save(profileId, shuffleJson.encodeToString(stored))
    },
)
