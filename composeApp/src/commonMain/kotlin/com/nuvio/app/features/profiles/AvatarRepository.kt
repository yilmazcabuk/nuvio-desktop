package com.nuvio.app.features.profiles

import co.touchlab.kermit.Logger
import com.nuvio.app.core.network.NuvioApi
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerConfigurationRepository
import com.nuvio.app.core.network.SupabaseProvider
import com.nuvio.app.features.membership.MemberAccessRepository
import com.nuvio.app.features.membership.MemberAssetStorage
import com.nuvio.app.features.profiles.application.AvatarAssets
import com.nuvio.app.features.profiles.application.AvatarSnapshot
import com.nuvio.app.features.profiles.application.LoadAvatars
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.rpc
import io.github.jan.supabase.storage.storage
import kotlin.time.Duration
import kotlin.time.TimeSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private const val MemberAvatarBucket = "membership-profile-avatars"

@Serializable
private data class StoredAvatarCatalogPayload(
    val items: List<AvatarRecord> = emptyList(),
    val memberItems: List<MemberAvatarRecord> = emptyList(),
    val storageRoot: String? = null,
)

@Serializable
internal data class AvatarRecord(
    val id: String,
    @SerialName("display_name") val displayName: String = "",
    @SerialName("storage_path") val storagePath: String = "",
    val category: String = "character",
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("is_active") val isActive: Boolean = true,
    @SerialName("bg_color") val bgColor: String? = null,
)

internal fun AvatarRecord.toDomain() = AvatarCatalogItem(
    id = id,
    displayName = displayName,
    storagePath = storagePath,
    category = category,
    sortOrder = sortOrder,
    isActive = isActive,
    bgColor = bgColor,
)

private fun AvatarCatalogItem.toWire() = AvatarRecord(
    id = id,
    displayName = displayName,
    storagePath = storagePath,
    category = category,
    sortOrder = sortOrder,
    isActive = isActive,
    bgColor = bgColor,
)

@Serializable
private data class MemberAvatarRecord(
    val id: String,
    @SerialName("display_name") val displayName: String,
    @SerialName("storage_path") val storagePath: String,
    val category: String,
    @SerialName("sort_order") val sortOrder: Int = 0,
    @SerialName("bg_color") val bgColor: String? = null,
    @SerialName("asset_version") val assetVersion: Int,
)

private fun MemberAvatarRecord.toDomain() = MemberAvatarCatalogItem(
    id = id,
    displayName = displayName,
    storagePath = storagePath,
    category = category,
    sortOrder = sortOrder,
    bgColor = bgColor,
    assetVersion = assetVersion,
)

private fun MemberAvatarCatalogItem.toWire() = MemberAvatarRecord(
    id = id,
    displayName = displayName,
    storagePath = storagePath,
    category = category,
    sortOrder = sortOrder,
    bgColor = bgColor,
    assetVersion = assetVersion,
)

object AvatarRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val log = Logger.withTag("AvatarRepository")
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val assets = object : AvatarAssets {
        override fun root(server: ServerConfiguration) = server.storageRootUrl
        override fun publicUrl(server: ServerConfiguration, path: String) = server.avatarStorageUrl(path)
        override suspend fun signedUrl(path: String, lifetime: Duration) =
            SupabaseProvider.client.storage[MemberAvatarBucket].createSignedUrl(path, lifetime)

        override fun loadCatalog(): AvatarSnapshot? {
            val payload = AvatarStorage.loadPayload().orEmpty().trim()
            if (payload.isEmpty()) return null
            val stored = runCatching {
                json.decodeFromString<StoredAvatarCatalogPayload>(payload)
            }.getOrNull() ?: return null
            return AvatarSnapshot(
                stored.items.map(AvatarRecord::toDomain),
                stored.memberItems.map(MemberAvatarRecord::toDomain),
                stored.storageRoot,
            )
        }

        override fun saveCatalog(snapshot: AvatarSnapshot) {
            val stored = StoredAvatarCatalogPayload(
                items = snapshot.items.map(AvatarCatalogItem::toWire),
                memberItems = snapshot.memberItems.map(MemberAvatarCatalogItem::toWire),
                storageRoot = snapshot.storageRoot,
            )
            AvatarStorage.savePayload(json.encodeToString(stored))
        }

        override suspend fun standardCatalog(server: ServerConfiguration): List<AvatarCatalogItem> {
            val records = if (server.isNuvioApi) {
                json.decodeFromString<List<AvatarRecord>>(
                    NuvioApi.request("GET", "/v1/avatars/catalog", authenticated = false, server = server),
                )
            } else {
                SupabaseProvider.client.postgrest.rpc("get_avatar_catalog").decodeList<AvatarRecord>()
            }
            return records.map(AvatarRecord::toDomain)
        }

        override suspend fun memberCatalog(): List<MemberAvatarCatalogItem> =
            SupabaseProvider.client.postgrest.rpc("get_member_profile_avatar_catalog")
                .decodeList<MemberAvatarRecord>().map(MemberAvatarRecord::toDomain)

        override fun cachedAvatar(item: MemberAvatarCatalogItem) =
            MemberAssetStorage.loadProfileAvatar(memberAvatarCacheKey(item))

        override suspend fun download(item: MemberAvatarCatalogItem) =
            SupabaseProvider.client.storage[MemberAvatarBucket].downloadAuthenticated(item.storagePath)

        override fun saveAvatar(item: MemberAvatarCatalogItem, bytes: ByteArray) =
            MemberAssetStorage.saveProfileAvatar(memberAvatarCacheKey(item), bytes)
    }

    private val loader: LoadAvatars = LoadAvatars(
        scope = scope,
        activeServer = { ServerConfigurationRepository.active.value },
        observeMembership = {
            MemberAccessRepository.ensureStarted()
            MemberAccessRepository.access
        },
        assets = assets,
        markNow = { TimeSource.Monotonic.markNow() },
        report = { error, message -> log.w(error) { message } },
    )

    val avatars = loader.avatars
    suspend fun shareableImageUrl(profile: NuvioProfile) = loader.shareableImageUrl(profile)
    suspend fun fetchAvatars() = loader.fetchAvatars()
    suspend fun refreshAvatars(force: Boolean = false) = loader.refreshAvatars(force)

    private fun memberAvatarCacheKey(item: MemberAvatarCatalogItem): String {
        val extension = item.storagePath.substringAfterLast('.', "img")
            .takeIf { it.length in 2..5 && it.all(Char::isLetterOrDigit) }
            ?: "img"
        return "${item.id}-v${item.assetVersion}.$extension"
    }
}
