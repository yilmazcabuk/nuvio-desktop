package com.nuvio.app.features.membership

import com.nuvio.app.core.network.ServerConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

interface ProfileBackgroundAssets {
    fun loadCatalog(): List<BackgroundAsset>?
    fun saveCatalog(items: List<BackgroundAsset>)
    suspend fun publicCatalog(server: ServerConfiguration): List<ProfileBackgroundCatalogItem>
    suspend fun memberCatalog(): List<BackgroundAsset>
    fun cachedImage(asset: BackgroundAsset, portrait: Boolean): ByteArray?
    fun saveImage(asset: BackgroundAsset, portrait: Boolean, bytes: ByteArray)
    suspend fun download(asset: BackgroundAsset, portrait: Boolean): ByteArray
}

class LoadProfileBackgrounds(
    private val scope: CoroutineScope,
    private val activeServer: () -> ServerConfiguration,
    private val rootOf: (ServerConfiguration) -> String,
    private val assets: ProfileBackgroundAssets,
    private val report: (Exception, String) -> Unit,
) {
    private val _catalog = MutableStateFlow<List<ProfileBackgroundCatalogItem>>(emptyList())
    val catalog: StateFlow<List<ProfileBackgroundCatalogItem>> = _catalog.asStateFlow()
    private var loadJob: Job? = null
    private var assetLoadJob: Job? = null
    private var remoteCatalog = emptyList<BackgroundAsset>()
    private var catalogRoot: String? = null
    private var cacheHydrated = false
    private var remoteLoaded = false

    fun ensureLoaded() {
        val server = activeServer()
        if (catalogRoot != rootOf(server)) {
            invalidate()
            catalogRoot = rootOf(server)
        }
        if (!server.isNuvioApi) hydrateFromCacheIfNeeded()
        if (remoteLoaded || loadJob?.isActive == true) return
        loadJob = scope.launch {
            try {
                if (server.isNuvioApi) {
                    val backgrounds = assets.publicCatalog(server)
                    if (server != activeServer()) return@launch
                    _catalog.value = backgrounds
                    remoteLoaded = true
                    return@launch
                }
                val items = assets.memberCatalog()
                if (server != activeServer()) return@launch
                remoteCatalog = items
                publishMetadata(items)
                assets.saveCatalog(items)
                remoteLoaded = true
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                report(error, "Unable to load supporter profile backgrounds")
            }
        }
    }

    fun loadSelectedAndPreload(id: String, portrait: Boolean) {
        ensureLoaded()
        if (activeServer().isNuvioApi) return
        remoteCatalog.firstOrNull { it.id == id }?.let { item ->
            loadCachedAndPublish(item, portrait)
        }
        assetLoadJob?.cancel()
        assetLoadJob = scope.launch {
            val initialSelected = remoteCatalog.firstOrNull { it.id == id }
            initialSelected?.let { loadAndPublish(it, portrait) }
            loadJob?.join()
            val selected = remoteCatalog.firstOrNull { it.id == id } ?: return@launch
            if (selected.assetVersion != initialSelected?.assetVersion) {
                loadAndPublish(selected, portrait)
            }
            coroutineScope {
                remoteCatalog
                    .filterNot { it.id == id }
                    .map { item -> launch { loadAndPublish(item, portrait) } }
                    .joinAll()
            }
        }
    }

    fun preloadLandscapeImages() {
        ensureLoaded()
        if (activeServer().isNuvioApi) return
        assetLoadJob?.cancel()
        assetLoadJob = scope.launch {
            val initialVersions = remoteCatalog.associate { it.id to it.assetVersion }
            preload(remoteCatalog, portrait = false)
            loadJob?.join()
            preload(
                items = remoteCatalog.filter { initialVersions[it.id] != it.assetVersion },
                portrait = false,
            )
        }
    }

    fun invalidate() {
        cacheHydrated = false
        remoteLoaded = false
        loadJob?.cancel()
        loadJob = null
        assetLoadJob?.cancel()
        assetLoadJob = null
        remoteCatalog = emptyList()
        _catalog.value = emptyList()
    }

    private fun hydrateFromCacheIfNeeded() {
        if (cacheHydrated) return
        cacheHydrated = true
        val items = assets.loadCatalog() ?: return
        remoteCatalog = items
        publishMetadata(items)
    }

    private fun publishMetadata(items: List<BackgroundAsset>) {
        val current = _catalog.value.associateBy(ProfileBackgroundCatalogItem::id)
        _catalog.value = items.map { item ->
            val cached = current[item.id]?.takeIf { it.assetVersion == item.assetVersion }
            ProfileBackgroundCatalogItem(
                id = item.id,
                displayName = item.displayName,
                landscapeImageBytes = cached?.landscapeImageBytes,
                portraitImageBytes = cached?.portraitImageBytes,
                assetVersion = item.assetVersion,
            )
        }
    }

    private fun loadCachedAndPublish(item: BackgroundAsset, portrait: Boolean) {
        val landscape = assets.cachedImage(item, portrait = false)
        val bytes = if (portrait && item.portraitStoragePath != null) {
            assets.cachedImage(item, portrait = true) ?: landscape
        } else {
            landscape
        } ?: return
        publishImage(item, portrait, bytes)
    }

    private suspend fun preload(items: List<BackgroundAsset>, portrait: Boolean) {
        coroutineScope {
            items.map { item -> launch { loadAndPublish(item, portrait) } }.joinAll()
        }
    }

    private suspend fun loadAndPublish(item: BackgroundAsset, portrait: Boolean) {
        try {
            val bytes = if (portrait) loadPortraitImage(item) else loadLandscapeImage(item)
            publishImage(item, portrait, bytes)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            report(error, "Unable to load supporter profile background ${item.id}")
        }
    }

    private fun publishImage(
        item: BackgroundAsset,
        portrait: Boolean,
        bytes: ByteArray,
    ) {
        _catalog.update { catalog ->
            catalog.map { background ->
                val current = if (portrait) background.portraitImageBytes else background.landscapeImageBytes
                when {
                    background.id != item.id || background.assetVersion != item.assetVersion -> background
                    current?.contentEquals(bytes) == true -> background
                    portrait -> background.copy(portraitImageBytes = bytes)
                    else -> background.copy(landscapeImageBytes = bytes)
                }
            }
        }
    }

    private suspend fun loadPortraitImage(item: BackgroundAsset): ByteArray {
        if (item.portraitStoragePath == null) return loadLandscapeImage(item)
        return try {
            loadImage(item, portrait = true)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            report(error, "Unable to load portrait background ${item.id}")
            loadLandscapeImage(item)
        }
    }

    private suspend fun loadLandscapeImage(item: BackgroundAsset): ByteArray = loadImage(item, portrait = false)

    private suspend fun loadImage(item: BackgroundAsset, portrait: Boolean): ByteArray =
        assets.cachedImage(item, portrait)
            ?: assets.download(item, portrait).also { assets.saveImage(item, portrait, it) }
}
