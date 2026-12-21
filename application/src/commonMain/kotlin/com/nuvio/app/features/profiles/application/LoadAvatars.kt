package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.features.membership.CosmeticEntitlement
import com.nuvio.app.features.membership.MemberAccess
import com.nuvio.app.features.profiles.AvatarCatalogItem
import com.nuvio.app.features.profiles.MemberAvatarCatalogItem
import com.nuvio.app.features.profiles.NuvioProfile
import com.nuvio.app.features.profiles.activeByCategory
import com.nuvio.app.features.profiles.availableAvatarCatalog
import com.nuvio.app.features.profiles.normalizedAvatarUrl
import com.nuvio.app.features.profiles.toAvatarCatalogItem
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

private val AvatarCatalogRefreshInterval = 15.minutes

data class AvatarSnapshot(
    val items: List<AvatarCatalogItem>,
    val memberItems: List<MemberAvatarCatalogItem>,
    val storageRoot: String?,
)

interface AvatarAssets {
    fun root(server: ServerConfiguration): String
    fun publicUrl(server: ServerConfiguration, path: String): String
    suspend fun signedUrl(path: String, lifetime: Duration): String
    fun loadCatalog(): AvatarSnapshot?
    fun saveCatalog(snapshot: AvatarSnapshot)
    suspend fun standardCatalog(server: ServerConfiguration): List<AvatarCatalogItem>
    suspend fun memberCatalog(): List<MemberAvatarCatalogItem>
    fun cachedAvatar(item: MemberAvatarCatalogItem): String?
    suspend fun download(item: MemberAvatarCatalogItem): ByteArray
    fun saveAvatar(item: MemberAvatarCatalogItem, bytes: ByteArray): String?
}

class LoadAvatars(
    private val scope: CoroutineScope,
    private val activeServer: () -> ServerConfiguration,
    private val observeMembership: () -> StateFlow<MemberAccess>,
    private val assets: AvatarAssets,
    private val markNow: () -> TimeMark,
    private val report: (Exception, String) -> Unit,
) {
    private val _avatars = MutableStateFlow<List<AvatarCatalogItem>>(emptyList())
    val avatars: StateFlow<List<AvatarCatalogItem>> = _avatars.asStateFlow()

    private var standardCatalog = emptyList<AvatarCatalogItem>()
    private var memberCatalog = emptyList<AvatarCatalogItem>()
    private var memberCatalogMetadata = emptyList<MemberAvatarCatalogItem>()
    private var standardLoaded = false
    private var catalogRoot: String? = null
    private var accessObserverStarted = false
    private var standardFetchInFlight: ServerConfiguration? = null
    private var memberFetchInFlight = false
    private var hasMemberAccess = false
    private var lastStandardRefresh: TimeMark? = null
    private var lastMemberRefresh: TimeMark? = null

    suspend fun shareableImageUrl(profile: NuvioProfile): String? {
        val server = activeServer()
        normalizedAvatarUrl(profile.avatarUrl)?.let { url -> return url.takeIf { it.startsWith(assets.root(server)) } }
        val avatar = profile.avatarId?.let { id -> avatars.value.firstOrNull { it.id == id } } ?: return null
        if (!avatar.memberOnly) return avatar.storagePath.takeIf { it.isNotBlank() }?.let { assets.publicUrl(server, it) }
        if (server.isNuvioApi) return null
        return try {
            assets.signedUrl(avatar.storagePath, 1.days)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            report(error, "Unable to share supporter avatar ${avatar.id}")
            null
        }
    }

    suspend fun fetchAvatars() {
        hydrateFromCacheIfNeeded()
        ensureMemberAccessObserver()
        if (standardLoaded && standardCatalog.isNotEmpty()) {
            publishCatalog()
            return
        }
        fetchStandardCatalog()
    }

    suspend fun refreshAvatars(force: Boolean = false) {
        hydrateFromCacheIfNeeded()
        ensureMemberAccessObserver()
        if (force || isRefreshDue(lastStandardRefresh)) {
            fetchStandardCatalog()
        }
        if (hasMemberAccess && (force || isRefreshDue(lastMemberRefresh))) {
            fetchMemberCatalog()
        }
    }

    private fun isRefreshDue(lastRefresh: TimeMark?): Boolean =
        lastRefresh == null || lastRefresh.elapsedNow() >= AvatarCatalogRefreshInterval

    private fun hydrateFromCacheIfNeeded() {
        val server = activeServer()
        if (catalogRoot == assets.root(server)) return
        catalogRoot = assets.root(server)
        standardLoaded = false
        standardCatalog = emptyList()
        memberCatalog = emptyList()
        memberCatalogMetadata = emptyList()
        lastStandardRefresh = null
        lastMemberRefresh = null
        publishCatalog()

        val stored = assets.loadCatalog() ?: return
        if (stored.storageRoot != catalogRoot && (stored.storageRoot != null || server.isNuvioApi)) return

        standardCatalog = stored.items.activeByCategory()
        memberCatalogMetadata = stored.memberItems
        memberCatalog = memberCatalogMetadata
            .mapNotNull(::loadCachedMemberAvatar)
            .sortedWith(compareBy({ it.category }, { it.sortOrder }))
        standardLoaded = standardCatalog.isNotEmpty()
        publishCatalog()
    }

    private fun ensureMemberAccessObserver() {
        if (accessObserverStarted) return
        accessObserverStarted = true
        val membership = observeMembership()
        hasMemberAccess = membership.value.entitlements
            .includes(CosmeticEntitlement.PROFILE_AVATARS)
        publishCatalog()
        if (hasMemberAccess) scope.launch { fetchMemberCatalog() }
        scope.launch {
            membership.collectLatest { access ->
                val nextAccess = access.entitlements.includes(CosmeticEntitlement.PROFILE_AVATARS)
                if (nextAccess == hasMemberAccess) return@collectLatest
                hasMemberAccess = nextAccess
                if (nextAccess) {
                    fetchMemberCatalog()
                } else {
                    publishCatalog()
                }
            }
        }
    }

    private suspend fun fetchStandardCatalog() {
        val server = activeServer()
        if (standardFetchInFlight == server) return
        standardFetchInFlight = server
        try {
            val items = assets.standardCatalog(server)
            if (server != activeServer()) return
            standardCatalog = items.activeByCategory()
            standardLoaded = true
            lastStandardRefresh = markNow()
            publishCatalog()
            saveCachedCatalog()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            report(error, "Failed to fetch avatar catalog")
        } finally {
            if (standardFetchInFlight == server) standardFetchInFlight = null
        }
    }

    private suspend fun fetchMemberCatalog() {
        val server = activeServer()
        if (server.isNuvioApi || memberFetchInFlight) return
        memberFetchInFlight = true
        try {
            val remote = assets.memberCatalog()
            if (server != activeServer()) return
            lastMemberRefresh = markNow()
            memberCatalogMetadata = remote
            saveCachedCatalog()
            val downloaded = coroutineScope {
                remote.map { item ->
                    async { loadMemberAvatar(item) }
                }.awaitAll().filterNotNull()
            }.sortedWith(compareBy({ it.category }, { it.sortOrder }))
            if (server != activeServer()) return
            memberCatalog = downloaded
            publishCatalog()
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            report(error, "Unable to load supporter avatar catalog")
        } finally {
            memberFetchInFlight = false
        }
    }

    private suspend fun loadMemberAvatar(item: MemberAvatarCatalogItem): AvatarCatalogItem? {
        if (activeServer().isNuvioApi) return null
        return try {
            val localImageUrl = assets.cachedAvatar(item)
                ?: assets.download(item).let { bytes -> assets.saveAvatar(item, bytes) }
                ?: return null
            item.toAvatarCatalogItem(localImageUrl)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            report(error, "Unable to load supporter avatar ${item.id}")
            null
        }
    }

    private fun loadCachedMemberAvatar(item: MemberAvatarCatalogItem): AvatarCatalogItem? {
        val localImageUrl = assets.cachedAvatar(item) ?: return null
        return item.toAvatarCatalogItem(localImageUrl)
    }

    private fun saveCachedCatalog() {
        assets.saveCatalog(AvatarSnapshot(standardCatalog, memberCatalogMetadata, catalogRoot))
    }

    private fun publishCatalog() {
        _avatars.value = availableAvatarCatalog(
            standardCatalog = standardCatalog,
            memberCatalog = memberCatalog,
            hasMemberAccess = hasMemberAccess && !activeServer().isNuvioApi,
        )
    }
}
