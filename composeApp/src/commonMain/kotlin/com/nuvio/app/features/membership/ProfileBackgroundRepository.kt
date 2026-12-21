package com.nuvio.app.features.membership

import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.features.profiles.storageRootUrl
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.storage.storage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val ProfileBackgroundBucket = "membership-profile-backgrounds"

object ProfileBackgroundRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("ProfileBackgroundRepository")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val assets = object : ProfileBackgroundAssets {
        override suspend fun publicCatalog(server: ServerConfiguration): List<ProfileBackgroundCatalogItem> {
            val body = NuvioApi.request("GET", "/v1/backgrounds/catalog", authenticated = false, server = server)
            return publicBackgrounds(server, body)
        }

        override suspend fun memberCatalog(): List<BackgroundAsset> =
            SupabaseProvider.client.postgrest.rpc("get_member_profile_background_catalog")
                .decodeList<SupabaseProfileBackgroundCatalogItem>().map { it.toDomain() }

        override fun loadCatalog(): List<BackgroundAsset>? {
            val payload = MemberAssetStorage.loadProfileBackgroundCatalogPayload().orEmpty().trim()
            if (payload.isEmpty()) return null
            val stored = runCatching {
                json.decodeFromString<StoredProfileBackgroundCatalogPayload>(payload)
            }.getOrNull() ?: return null
            return stored.items.map { it.toDomain() }
        }

        override fun saveCatalog(items: List<BackgroundAsset>) {
            val stored = items.map {
                SupabaseProfileBackgroundCatalogItem(
                    it.id, it.displayName, it.storagePath, it.portraitStoragePath, it.assetVersion,
                )
            }
            MemberAssetStorage.saveProfileBackgroundCatalogPayload(
                json.encodeToString(StoredProfileBackgroundCatalogPayload(stored)),
            )
        }

        private fun key(item: BackgroundAsset, portrait: Boolean) =
            if (portrait) "${item.id}-portrait-v${item.assetVersion}" else "${item.id}-v${item.assetVersion}"

        override fun cachedImage(asset: BackgroundAsset, portrait: Boolean) =
            MemberAssetStorage.loadProfileBackground(key(asset, portrait))

        override fun saveImage(asset: BackgroundAsset, portrait: Boolean, bytes: ByteArray) {
            MemberAssetStorage.saveProfileBackground(key(asset, portrait), bytes)
        }

        override suspend fun download(asset: BackgroundAsset, portrait: Boolean) =
            SupabaseProvider.client.storage[ProfileBackgroundBucket]
                .downloadAuthenticated(if (portrait) requireNotNull(asset.portraitStoragePath) else asset.storagePath)
    }

    private val backgrounds = LoadProfileBackgrounds(
        scope = scope,
        activeServer = { ServerConfigurationRepository.active.value },
        rootOf = { it.storageRootUrl },
        assets = assets,
        report = { error, message -> log.w(error) { message } },
    )

    val catalog = backgrounds.catalog
    fun ensureLoaded() = backgrounds.ensureLoaded()
    fun loadSelectedAndPreload(id: String, portrait: Boolean) = backgrounds.loadSelectedAndPreload(id, portrait)
    fun preloadLandscapeImages() = backgrounds.preloadLandscapeImages()
    fun invalidate() = backgrounds.invalidate()

    // The native API serves built-in backgrounds publicly. Let Coil cache them by server URL.
    internal fun publicBackgrounds(server: ServerConfiguration, body: String): List<ProfileBackgroundCatalogItem> =
        json.decodeFromString<List<SupabaseProfileBackgroundCatalogItem>>(body).map { item ->
            ProfileBackgroundCatalogItem(
                id = item.id,
                displayName = item.displayName,
                assetVersion = item.assetVersion,
                publicImageUrl = "${server.storageRootUrl}$ProfileBackgroundBucket/${item.storagePath}?v=${item.assetVersion}",
            )
        }
}

@Serializable
private data class StoredProfileBackgroundCatalogPayload(
    val items: List<SupabaseProfileBackgroundCatalogItem> = emptyList(),
)

@Serializable
private data class SupabaseProfileBackgroundCatalogItem(
    val id: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("storage_path") val storagePath: String,
    @SerialName("portrait_storage_path") val portraitStoragePath: String? = null,
    @SerialName("asset_version") val assetVersion: Int,
)

private fun SupabaseProfileBackgroundCatalogItem.toDomain() =
    BackgroundAsset(id, displayName, storagePath, portraitStoragePath, assetVersion)
