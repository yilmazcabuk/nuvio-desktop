package com.nuvio.app.features.profiles

import co.touchlab.kermit.Logger
import com.nuvio.app.core.auth.AuthRepository
import com.nuvio.app.core.auth.AuthState
import com.nuvio.app.core.network.NuvioApiException
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.core.poster.CustomPosterUrlRepository
import com.nuvio.app.core.sync.ProfileSettingsSync
import com.nuvio.app.core.sync.putSyncOriginClientId
import com.nuvio.app.core.tracking.ensureTrackingProvidersRegistered
import com.nuvio.app.core.ui.CardDepthStyleRepository
import com.nuvio.app.core.ui.PosterCardStyleRepository
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.collection.CollectionMobileSettingsRepository
import com.nuvio.app.features.collection.CollectionRepository
import com.nuvio.app.features.details.MetaScreenSettingsRepository
import com.nuvio.app.features.downloads.DownloadsRepository
import com.nuvio.app.features.home.HomeCatalogSettingsRepository
import com.nuvio.app.features.home.HomeRepository
import com.nuvio.app.features.library.LibraryDisplaySettingsRepository
import com.nuvio.app.features.library.LibraryRepository
import com.nuvio.app.features.mdblist.MdbListSettingsRepository
import com.nuvio.app.features.notifications.EpisodeReleaseNotificationsRepository
import com.nuvio.app.features.p2p.P2pSettingsRepository
import com.nuvio.app.features.player.PlayerSettingsRepository
import com.nuvio.app.features.plugins.PluginRepository
import com.nuvio.app.features.profiles.application.EditProfiles
import com.nuvio.app.features.profiles.application.ManageProfilePins
import com.nuvio.app.features.profiles.application.PinMessage
import com.nuvio.app.features.profiles.application.ProfileCache
import com.nuvio.app.features.profiles.application.ProfilePinService
import com.nuvio.app.features.profiles.application.ProfilePinStore
import com.nuvio.app.features.profiles.application.ProfileSession
import com.nuvio.app.features.profiles.application.ProfileSnapshot
import com.nuvio.app.features.profiles.application.RememberedPin
import com.nuvio.app.features.profiles.application.RemoteProfileDirectory
import com.nuvio.app.features.search.SearchHistoryRepository
import com.nuvio.app.features.search.SearchRepository
import com.nuvio.app.features.servers.ServerRepository
import com.nuvio.app.features.settings.ThemeSettingsRepository
import com.nuvio.app.features.streams.StreamBadgeSettingsRepository
import com.nuvio.app.features.tmdb.TmdbSettingsRepository
import com.nuvio.app.features.tracking.TrackingProviderRegistry
import com.nuvio.app.features.tracking.TrackingSettingsRepository
import com.nuvio.app.features.usenet.UsenetRepository
import com.nuvio.app.features.watched.WatchedRepository
import com.nuvio.app.features.watchprogress.ContinueWatchingPreferencesRepository
import com.nuvio.app.features.watchprogress.WatchProgressRepository
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

@Serializable
private data class StoredProfilePayload(
    val userId: String,
    val activeProfileIndex: Int = 1,
    val hasEverSelectedProfile: Boolean = false,
    val rememberLastProfileEnabled: Boolean = false,
    val profiles: List<ProfileRecord> = emptyList(),
)

object ProfileRepository {
    private val log = Logger.withTag("ProfileRepository")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val nuvioApi = NuvioProfileApi()
    private val usesNuvioApi: Boolean get() = ServerConfigurationRepository.active.value.isNuvioApi
    private val cache = object : ProfileCache {
        override fun load(): ProfileSnapshot? {
            val payload = ProfileStorage.loadPayload().orEmpty().trim()
            if (payload.isEmpty()) return null
            val stored = runCatching { json.decodeFromString<StoredProfilePayload>(payload) }.getOrNull() ?: return null
            return ProfileSnapshot(
                stored.userId,
                stored.activeProfileIndex,
                stored.hasEverSelectedProfile,
                stored.rememberLastProfileEnabled,
                stored.profiles.map(ProfileRecord::toDomain),
            )
        }

        override fun save(snapshot: ProfileSnapshot) {
            val stored = StoredProfilePayload(
                snapshot.userId,
                snapshot.activeProfileIndex,
                snapshot.hasEverSelectedProfile,
                snapshot.rememberLastProfileEnabled,
                snapshot.profiles.map(NuvioProfile::toWire),
            )
            ProfileStorage.savePayload(json.encodeToString(stored))
        }
    }

    private val remote = object : RemoteProfileDirectory {
        override suspend fun load(userId: String?): List<NuvioProfile>? {
            return if (usesNuvioApi) {
                nuvioApi.profiles(userId ?: return null)
            } else {
                SupabaseProvider.client.postgrest.rpc("sync_pull_profiles").decodeList<ProfileRecord>()
                    .map(ProfileRecord::toDomain)
            }
        }

        override suspend fun save(profiles: List<ProfileSlot>, changedIndex: Int) {
            if (usesNuvioApi) {
                // Omitted profiles are preserved. Avoid overwriting edits from other clients.
                nuvioApi.upsert(profiles.single { it.index == changedIndex }.toPayload())
            } else {
                val params = buildJsonObject {
                    put("p_client_max_profiles", MAX_PROFILES)
                    put("p_profiles", json.encodeToJsonElement(profiles.map(ProfileSlot::toPayload)))
                    putSyncOriginClientId()
                }
                SupabaseProvider.client.postgrest.rpc("sync_push_profiles", params)
            }
        }

        override suspend fun delete(profileIndex: Int): Boolean {
            if (usesNuvioApi) {
                nuvioApi.delete(profileIndex)
                return true
            } else {
                val params = buildJsonObject {
                    put("p_profile_id", profileIndex)
                    putSyncOriginClientId()
                }
                SupabaseProvider.client.postgrest.rpc("sync_delete_profile_data", params)
            }
            return false
        }
    }

    private val session: ProfileSession = ProfileSession(
        account = { AuthRepository.state.value },
        worker = Dispatchers.Default,
        cache = cache,
        remote = remote,
        onThemeChanged = { ThemeSettingsRepository.onProfileChanged() },
        onPosterChanged = { CustomPosterUrlRepository.onProfileChanged() },
        onProfileChanged = ::notifyProfileChanged,
        preloaders = {
            buildList<suspend (Int) -> Unit> {
                add { index -> WatchedRepository.preload(index) }
                add { index -> WatchProgressRepository.preload(index) }
                if (com.nuvio.app.core.build.AppFeaturePolicy.pluginsEnabled) {
                    add { index -> PluginRepository.preload(index) }
                }
            }
        },
        syncPinCache = ::syncPinCache,
        removePin = { ProfilePinCacheStorage.removePayload(it) },
        clearProfileServices = {
            ServerRepository.removeProfile(it)
            UsenetRepository.removeProfile(it)
        },
        signOutIfInvalid = { error, source -> AuthRepository.signOutIfSessionInvalid(error, source) },
        report = { error, message -> log.e(error) { message } },
    )

    val state = session.state
    val activeProfileId: Int get() = session.activeProfileId

    fun setRememberLastProfileEnabled(enabled: Boolean) = session.setRememberLastProfileEnabled(enabled)
    fun loadCachedProfiles() = session.loadCachedProfiles()
    fun ensureLoaded(userId: String) = session.ensureLoaded(userId)
    fun clearInMemory() = session.clearInMemory()
    suspend fun pullProfiles() = session.pullProfiles()
    suspend fun preload(profileIndex: Int) = session.preload(profileIndex)
    suspend fun switchToProfile(profileIndex: Int) = session.switchToProfile(profileIndex)
    suspend fun deleteProfile(profileIndex: Int) = session.deleteProfile(profileIndex)

    private fun notifyProfileChanged(profileIndex: Int) {
        WatchedRepository.onProfileChanged(profileIndex)
        TrackingSettingsRepository.onProfileChanged()
        ensureTrackingProvidersRegistered()
        TrackingProviderRegistry.onProfileChanged()
        LibraryRepository.onProfileChanged(profileIndex)
        LibraryDisplaySettingsRepository.onProfileChanged()
        WatchProgressRepository.onProfileChanged(profileIndex)
        AddonRepository.onProfileChanged(profileIndex)
        if (com.nuvio.app.core.build.AppFeaturePolicy.pluginsEnabled) {
            PluginRepository.onProfileChanged(profileIndex)
        }
        ThemeSettingsRepository.onProfileChanged()
        PosterCardStyleRepository.onProfileChanged()
        CardDepthStyleRepository.onProfileChanged()
        PlayerSettingsRepository.onProfileChanged()
        StreamBadgeSettingsRepository.onProfileChanged()
        P2pSettingsRepository.onProfileChanged()
        UsenetRepository.onProfileChanged()
        HomeCatalogSettingsRepository.onProfileChanged()
        HomeRepository.clear()
        MetaScreenSettingsRepository.onProfileChanged()
        com.nuvio.app.features.shuffle.EpisodeShuffleRepository.onProfileChanged()
        ContinueWatchingPreferencesRepository.onProfileChanged()
        com.nuvio.app.features.watchprogress.ContinueWatchingEnrichmentCache.onProfileChanged()
        EpisodeReleaseNotificationsRepository.onProfileChanged()
        TmdbSettingsRepository.onProfileChanged()
        MdbListSettingsRepository.onProfileChanged()
        SearchHistoryRepository.onProfileChanged()
        SearchRepository.reset()
        CollectionRepository.onProfileChanged()
        CollectionMobileSettingsRepository.onProfileChanged()
        DownloadsRepository.onProfileChanged()
        ServerRepository.onProfileChanged()
        ProfileSettingsSync.onProfileChanged()
    }

    private val editor = EditProfiles(account = { AuthRepository.state.value }, directory = session)

    suspend fun createProfile(
        name: String,
        avatarColorHex: String,
        avatarId: String? = null,
        avatarUrl: String? = null,
        usesPrimaryAddons: Boolean = false,
    ): ProfileCreationResult = editor.create(
        ProfileFields(name, avatarColorHex, avatarId, avatarUrl, usesPrimaryAddons = usesPrimaryAddons),
    )

    suspend fun updateProfile(
        profileIndex: Int,
        name: String,
        avatarColorHex: String,
        avatarId: String? = null,
        avatarUrl: String? = null,
        profileBackgroundId: String? = null,
        profileBackgroundUrl: String? = null,
        usesPrimaryAddons: Boolean = false,
    ) {
        editor.update(
            profileIndex,
            ProfileFields(
                name = name,
                avatarColorHex = avatarColorHex,
                avatarId = avatarId,
                avatarUrl = avatarUrl,
                profileBackgroundId = profileBackgroundId,
                profileBackgroundUrl = profileBackgroundUrl,
                usesPrimaryAddons = usesPrimaryAddons,
            ),
        )
    }

    private val remotePins = object : ProfilePinService {
        override fun isRejection(error: Throwable) = error is NuvioApiException

        override suspend fun verifyPin(profileIndex: Int, pin: String): PinVerifyResult {
            return if (usesNuvioApi) {
                nuvioApi.verifyPin(profileIndex, pin)
            } else {
                val params = buildJsonObject {
                    put("p_profile_id", profileIndex)
                    put("p_pin", pin)
                }
                SupabaseProvider.client.postgrest.rpc("verify_profile_pin", params).decodeSingle<PinVerifyResponse>().toDomain()
            }
        }

        override suspend fun setPin(profileIndex: Int, pin: String, currentPin: String?) {
            if (usesNuvioApi) {
                nuvioApi.setPin(profileIndex, pin, currentPin)
            } else {
                val params = buildJsonObject {
                    put("p_profile_id", profileIndex)
                    put("p_pin", pin)
                    currentPin?.let { put("p_current_pin", it) }
                }
                SupabaseProvider.client.postgrest.rpc("set_profile_pin", params)
            }
        }

        override suspend fun clearPin(profileIndex: Int, currentPin: String?) {
            if (usesNuvioApi) {
                nuvioApi.clearPin(profileIndex, currentPin)
            } else {
                val params = buildJsonObject {
                    put("p_profile_id", profileIndex)
                    currentPin?.let { put("p_current_pin", it) }
                }
                SupabaseProvider.client.postgrest.rpc("clear_profile_pin", params)
            }
        }

        override suspend fun clearPinWithPassword(profileIndex: Int, accountPassword: String) {
            if (usesNuvioApi) {
                nuvioApi.resetPin(profileIndex, accountPassword)
            } else {
                val params = buildJsonObject {
                    put("p_account_password", accountPassword)
                    put("p_profile_id", profileIndex)
                }
                SupabaseProvider.client.postgrest.rpc("clear_profile_pin_with_account_password", params)
            }
        }
    }

    private val pinStore = object : ProfilePinStore {
        override fun remember(profileIndex: Int, pin: String, updatedAt: String) {
            val salt = generateProfilePinSalt()
            val payload = CachedProfilePinPayload(
                salt = salt,
                digest = hashProfilePin(profileIndex = profileIndex, salt = salt, pin = pin),
                profileUpdatedAt = updatedAt,
            )
            ProfilePinCacheStorage.savePayload(profileIndex, json.encodeToString(payload))
        }

        override fun read(profileIndex: Int, discardMalformed: Boolean): RememberedPin? {
            val raw = ProfilePinCacheStorage.loadPayload(profileIndex).orEmpty().trim()
            if (raw.isEmpty()) return null
            val cached = runCatching { json.decodeFromString<CachedProfilePinPayload>(raw) }.getOrNull()
            if (cached == null) {
                if (discardMalformed) remove(profileIndex)
                return null
            }
            return RememberedPin(cached.profileUpdatedAt) { pin ->
                hashProfilePin(profileIndex = profileIndex, salt = cached.salt, pin = pin) == cached.digest
            }
        }

        override fun remove(profileIndex: Int) = ProfilePinCacheStorage.removePayload(profileIndex)
    }

    private val pins: ManageProfilePins = ManageProfilePins(
        authenticated = { AuthRepository.state.value is AuthState.Authenticated },
        remote = remotePins,
        cache = pinStore,
        refresh = { pullProfiles() },
        profile = { index -> state.value.profiles.find { it.profileIndex == index } },
        text = { message ->
            getString(when (message) {
                PinMessage.SetOffline -> Res.string.profile_pin_set_requires_internet
                PinMessage.SetFailed -> Res.string.profile_pin_set_failed
                PinMessage.ClearOffline -> Res.string.profile_pin_clear_requires_internet
                PinMessage.ClearFailed -> Res.string.profile_pin_clear_failed
                PinMessage.Missing -> Res.string.profile_pin_offline_verification_requires_online
                PinMessage.Stale -> Res.string.profile_pin_changed_requires_refresh
                PinMessage.Incorrect -> Res.string.pin_incorrect
            })
        },
        report = { error, message -> log.e(error) { message } },
    )

    private fun syncPinCache(profiles: List<NuvioProfile>) { pins.syncPinCache(profiles) }

    suspend fun verifyPin(profileIndex: Int, pin: String) = pins.verifyPin(profileIndex, pin)
    suspend fun setPin(profileIndex: Int, pin: String, currentPin: String? = null) =
        pins.setPin(profileIndex, pin, currentPin)
    suspend fun clearPin(profileIndex: Int, currentPin: String? = null) =
        pins.clearPin(profileIndex, currentPin)
    suspend fun clearPinWithPassword(profileIndex: Int, accountPassword: String) =
        pins.clearPinWithPassword(profileIndex, accountPassword)

    suspend fun pullProfileLocks(): List<ProfileLockState> {
        return runCatching {
            if (usesNuvioApi) {
                nuvioApi.locks()
            } else {
                SupabaseProvider.client.postgrest.rpc("sync_pull_profile_locks").decodeList<ProfileLockState>()
            }
        }.getOrElse { e ->
            log.e(e) { "Failed to pull profile locks" }
            emptyList()
        }
    }
}

@kotlinx.serialization.Serializable
data class ProfileLockState(
    @kotlinx.serialization.SerialName("profile_index") val profileIndex: Int,
    @kotlinx.serialization.SerialName("pin_enabled") val pinEnabled: Boolean = false,
    @kotlinx.serialization.SerialName("pin_locked_until") val pinLockedUntil: String? = null,
)
