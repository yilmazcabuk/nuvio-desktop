package com.nuvio.app.features.profiles.application

import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.features.membership.CosmeticEntitlement
import com.nuvio.app.features.membership.CosmeticEntitlements
import com.nuvio.app.features.membership.MemberAccess
import com.nuvio.app.features.profiles.AvatarCatalogItem
import com.nuvio.app.features.profiles.MemberAvatarCatalogItem
import com.nuvio.app.features.profiles.NuvioProfile
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TestTimeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest

class LoadAvatarsTest {
    private class Assets(scope: CoroutineScope) : AvatarAssets {
        val clock = TestTimeSource()
        var server = ServerConfiguration("https://one/", "key", ServerCapabilities(true, false), false)
        val member = MemberAccess(entitlements = CosmeticEntitlements(setOf(CosmeticEntitlement.PROFILE_AVATARS)))
        val membership = MutableStateFlow(MemberAccess.None)
        val loader = LoadAvatars(scope, { server }, { membership }, this, clock::markNow) { error, _ -> throw error }
        var saved: AvatarSnapshot? = null
        var fetches = 0
        var downloads = 0
        var onFetch: () -> Unit = {}
        var onDownload: () -> Unit = {}
        override fun root(server: ServerConfiguration) = server.backendUrl
        override fun publicUrl(server: ServerConfiguration, path: String) = root(server) + path
        override suspend fun signedUrl(path: String, lifetime: Duration): String {
            assertEquals(1.days, lifetime)
            return "signed"
        }

        override fun loadCatalog() = saved
        override fun saveCatalog(snapshot: AvatarSnapshot) { saved = snapshot }
        override suspend fun standardCatalog(server: ServerConfiguration): List<AvatarCatalogItem> {
            fetches++
            onFetch()
            return listOf(
                AvatarCatalogItem("b", sortOrder = 2),
                AvatarCatalogItem("a", storagePath = "a.jpg", sortOrder = 1),
                AvatarCatalogItem("old", isActive = false),
            )
        }
        override suspend fun memberCatalog() = listOf(MemberAvatarCatalogItem("gold", "Gold", "gold.jpg", "stars", assetVersion = 1))
        override fun cachedAvatar(item: MemberAvatarCatalogItem) = null
        override suspend fun download(item: MemberAvatarCatalogItem): ByteArray {
            onDownload()
            downloads++
            return byteArrayOf(1)
        }
        override fun saveAvatar(item: MemberAvatarCatalogItem, bytes: ByteArray) = "local"
    }

    @Test
    fun filtersInactiveRefreshesAtFifteenMinutesAndRestrictsSharingToServerUrls() = runTest {
        val assets = Assets(backgroundScope)
        val loader = assets.loader
        loader.fetchAvatars()
        assertEquals(listOf("a", "b"), loader.avatars.value.map { it.id })
        assertEquals("https://one/a.jpg", loader.shareableImageUrl(NuvioProfile(avatarId = "a")))
        assertNull(loader.shareableImageUrl(NuvioProfile(avatarUrl = "https://other/a.jpg", avatarId = "a")))
        assets.clock += 14.minutes
        loader.refreshAvatars()
        assertEquals(1, assets.fetches)
        assets.clock += 1.minutes
        loader.refreshAvatars()
        loader.refreshAvatars(force = true)
        assertEquals(3, assets.fetches)
    }

    @Test
    fun memberAccessAddsAndRemovesPrivateAvatarsAndNativeServersUseOnlyPublicAssets() = runTest {
        val assets = Assets(backgroundScope)
        val loader = assets.loader
        loader.fetchAvatars()
        assets.membership.value = assets.member
        testScheduler.runCurrent()
        assertEquals("signed", loader.shareableImageUrl(NuvioProfile(avatarId = "gold")))
        assets.membership.value = MemberAccess.None
        testScheduler.runCurrent()
        assertNull(loader.shareableImageUrl(NuvioProfile(avatarId = "gold")))
        assets.server = assets.server.copy(backendUrl = "https://two/", discoveryVersion = 2, apiVersion = "v1")
        assets.membership.value = assets.member
        loader.refreshAvatars()
        testScheduler.runCurrent()
        assertEquals(1, assets.downloads)
        assertEquals(listOf("a", "b"), loader.avatars.value.map { it.id })
    }

    @Test
    fun cachedLegacyAssetsAreAcceptedOnlyOnLegacyServersAndCancelledFetchCanRetry() = runTest {
        val assets = Assets(backgroundScope)
        assets.saved = AvatarSnapshot(listOf(AvatarCatalogItem("cached")), emptyList(), null)
        assets.loader.fetchAvatars()
        assertEquals(0, assets.fetches)
        assets.server = assets.server.copy(backendUrl = "https://two/", discoveryVersion = 2, apiVersion = "v1")
        assets.onFetch = { throw CancellationException() }
        assertFailsWith<CancellationException> { assets.loader.fetchAvatars() }
        assets.onFetch = {}
        assets.loader.fetchAvatars()
        assertEquals(2, assets.fetches)
        assertEquals("https://two/", assets.saved?.storageRoot)
    }

    @Test
    fun accountSwitchDuringMemberImageDownloadDoesNotPublishThePreviousServersAssets() = runTest {
        val assets = Assets(backgroundScope)
        assets.loader.fetchAvatars()
        assets.onDownload = { assets.server = assets.server.copy(backendUrl = "https://two/") }
        assets.membership.value = assets.member
        testScheduler.runCurrent()
        assertEquals(1, assets.downloads)
        assertEquals(listOf("a", "b"), assets.loader.avatars.value.map { it.id })
    }
}
