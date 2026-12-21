package com.nuvio.app.features.collection

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.AddonRepository
import com.nuvio.app.features.addons.ManagedAddon
import com.nuvio.app.features.addons.displayTitle
import com.nuvio.app.features.addons.enabledAddons
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.collections_import_error_collection_blank_id
import nuvio.composeapp.generated.resources.collections_import_error_collection_blank_title
import nuvio.composeapp.generated.resources.collections_import_error_collection_duplicate_id
import nuvio.composeapp.generated.resources.collections_import_error_empty_json
import nuvio.composeapp.generated.resources.collections_import_error_folder_blank_id
import nuvio.composeapp.generated.resources.collections_import_error_folder_blank_title
import nuvio.composeapp.generated.resources.collections_import_error_folder_duplicate_id
import nuvio.composeapp.generated.resources.collections_import_error_invalid_json
import nuvio.composeapp.generated.resources.collections_import_error_source_blank_fields
import nuvio.composeapp.generated.resources.collections_import_error_trakt_list_id
import org.jetbrains.compose.resources.getString
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

object CollectionRepository {
    private val log = Logger.withTag("CollectionRepository")
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _collections = MutableStateFlow<List<Collection>>(emptyList())
    val collections: StateFlow<List<Collection>> = _collections.asStateFlow()
    private val _localChangeEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    internal val localChangeEvents: SharedFlow<Unit> = _localChangeEvents.asSharedFlow()
    private var rawCollectionsJson: JsonElement = JsonArray(emptyList())

    private var hasLoaded = false

    fun initialize() {
        if (hasLoaded) return
        hasLoaded = true
        val payload = CollectionStorage.loadPayload()
        if (payload.isNullOrBlank()) return

        runCatching {
            val parsed = json.parseToJsonElement(payload)
            rawCollectionsJson = parsed
            val decoded = json.decodeFromJsonElement<List<StoredCollection>>(parsed).map { it.restore() }
            val normalized = normalizeCollections(decoded, source = "local storage")
            _collections.value = CollectionMobileSettingsRepository.applyToCollections(normalized)
            if (normalized.size != decoded.size) {
                persist(sync = false)
            }
        }.onFailure { e ->
            log.e(e) { "Failed to load collections from storage" }
        }
    }

    fun onProfileChanged() {
        hasLoaded = false
        _collections.value = emptyList()
        rawCollectionsJson = JsonArray(emptyList())
    }

    fun clearLocalState() {
        hasLoaded = false
        _collections.value = emptyList()
        rawCollectionsJson = JsonArray(emptyList())
    }

    fun getCollection(id: String): Collection? =
        _collections.value.find { it.id == id }

    private val edits = EditCollections(
        load = {
            ensureLoaded()
            _collections.value
        },
        applySettings = CollectionMobileSettingsRepository::applyToCollection,
        save = {
            _collections.value = it
            persist()
        },
    )

    fun addCollection(collection: Collection) = edits.add(collection)
    fun updateCollection(collection: Collection) = edits.update(collection)
    fun removeCollection(collectionId: String) = edits.remove(collectionId)

    fun setCollections(collections: List<Collection>) {
        ensureLoaded()
        val normalized = normalizeCollections(collections, source = "setCollections")
        _collections.value = CollectionMobileSettingsRepository.applyToCollections(normalized)
        persist()
    }

    fun moveUp(index: Int) {
        moveByIndex(index, index - 1)
    }

    fun moveDown(index: Int) {
        moveByIndex(index, index + 1)
    }

    fun moveByIndex(fromIndex: Int, toIndex: Int) = edits.move(fromIndex, toIndex)

    fun exportToJson(): String {
        ensureLoaded()
        return mergedCollectionsJson().toString()
    }

    fun importFromJson(jsonString: String): Result<List<Collection>> {
        return runCatching {
            val validation = validateJson(jsonString)
            if (!validation.valid) {
                throw IllegalArgumentException(validation.error.orEmpty())
            }
            rawCollectionsJson = json.parseToJsonElement(jsonString)
            val imported = json.decodeFromString<List<StoredCollection>>(jsonString).map { it.restore() }.deduplicatedById()
            _collections.value = CollectionMobileSettingsRepository.applyToCollections(imported)
            persist()
            imported
        }
    }

    fun validateJson(jsonString: String): ValidationResult {
        if (jsonString.isBlank()) {
            return ValidationResult(
                valid = false,
                error = runBlocking { getString(Res.string.collections_import_error_empty_json) },
            )
        }
        return try {
            val collections = json.decodeFromString<List<StoredCollection>>(jsonString).map { it.restore() }
            validateImportModel(collections)?.let { error ->
                return ValidationResult(valid = false, error = error.localizedMessage())
            }
            ValidationResult(
                valid = true,
                collectionCount = collections.size,
                folderCount = collections.sumOf { it.folders.size },
            )
        } catch (e: Exception) {
            ValidationResult(
                valid = false,
                error = runBlocking {
                    getString(Res.string.collections_import_error_invalid_json, e.message.orEmpty())
                },
            )
        }
    }

    @OptIn(ExperimentalUuidApi::class)
    fun generateId(): String = Uuid.random().toString()

    fun getAvailableCatalogs(): List<AvailableCatalog> {
        val addons = AddonRepository.uiState.value.addons.enabledAddons()
        return addons.mapNotNull { addon ->
            val manifest = addon.manifest ?: return@mapNotNull null
            addon to manifest
        }.flatMap { (addon, manifest) ->
            manifest.catalogs
                .filter { catalog -> catalog.extra.none { it.isRequired && it.name != "genre" } }
                .map { catalog ->
                    val genreExtra = catalog.extra.firstOrNull { it.name == "genre" }
                    AvailableCatalog(
                        addonId = manifest.id,
                        addonName = addon.displayTitle,
                        type = catalog.type,
                        catalogId = catalog.id,
                        catalogName = catalog.name,
                        genreOptions = genreExtra?.options.orEmpty(),
                        genreRequired = genreExtra?.isRequired == true,
                    )
                }
        }
    }

    internal fun applyFromRemote(collections: List<Collection>, rawJson: JsonElement) {
        rawCollectionsJson = rawJson
        val normalized = normalizeCollections(collections, source = "remote sync")
        _collections.value = CollectionMobileSettingsRepository.applyToCollections(normalized)
        persist(sync = false)
    }

    internal fun onMobileSettingsChanged() {
        if (!hasLoaded) return
        _collections.value = CollectionMobileSettingsRepository.applyToCollections(
            _collections.value.deduplicatedById(),
        )
    }

    private fun normalizeCollections(collections: List<Collection>, source: String): List<Collection> {
        val normalized = collections.deduplicatedById()
        if (normalized.size != collections.size) {
            log.w {
                "Dropped ${collections.size - normalized.size} duplicate collection IDs from $source"
            }
        }
        return normalized
    }

    private fun ensureLoaded() {
        if (!hasLoaded) initialize()
    }

    private fun persist(sync: Boolean = true) {
        runCatching {
            CollectionStorage.savePayload(mergedCollectionsJson().toString())
            if (sync) {
                _localChangeEvents.tryEmit(Unit)
            }
        }.onFailure { e ->
            log.e(e) { "Failed to persist collections" }
        }
    }

    private fun mergedCollectionsJson(): JsonArray =
        CollectionJsonPreserver.merge(json, rawCollectionsJson, _collections.value).also {
            rawCollectionsJson = it
        }
}

private fun CollectionImportModelError.localizedMessage(): String =
    runBlocking {
        when (this@localizedMessage) {
            is CollectionImportModelError.BlankCollectionId ->
                getString(Res.string.collections_import_error_collection_blank_id, collectionIndex)
            is CollectionImportModelError.DuplicateCollectionId ->
                getString(Res.string.collections_import_error_collection_duplicate_id, collectionId)
            is CollectionImportModelError.BlankCollectionTitle ->
                getString(Res.string.collections_import_error_collection_blank_title, collectionId)
            is CollectionImportModelError.BlankFolderId ->
                getString(Res.string.collections_import_error_folder_blank_id, folderIndex, collectionTitle)
            is CollectionImportModelError.DuplicateFolderId ->
                getString(Res.string.collections_import_error_folder_duplicate_id, folderId, collectionTitle)
            is CollectionImportModelError.BlankFolderTitle ->
                getString(Res.string.collections_import_error_folder_blank_title, folderId, collectionTitle)
            is CollectionImportModelError.InvalidTraktListId ->
                getString(Res.string.collections_import_error_trakt_list_id, sourceIndex, folderTitle)
            is CollectionImportModelError.BlankSourceFields ->
                getString(Res.string.collections_import_error_source_blank_fields, sourceIndex, folderTitle)
        }
    }
