package com.nuvio.app.features.collection

import com.nuvio.app.features.trakt.TraktPublicListSourceResolver
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import nuvio.composeapp.generated.resources.Res
import nuvio.composeapp.generated.resources.collections_editor_media_movies_suffix
import nuvio.composeapp.generated.resources.collections_editor_media_series_suffix
import nuvio.composeapp.generated.resources.collections_editor_resolved_trakt_list
import nuvio.composeapp.generated.resources.collections_editor_tmdb_collection_title_format
import nuvio.composeapp.generated.resources.collections_editor_tmdb_director_title_format
import nuvio.composeapp.generated.resources.collections_editor_tmdb_discover
import nuvio.composeapp.generated.resources.collections_editor_tmdb_invalid_id_error
import nuvio.composeapp.generated.resources.collections_editor_tmdb_list_title_format
import nuvio.composeapp.generated.resources.collections_editor_tmdb_load_error
import nuvio.composeapp.generated.resources.collections_editor_tmdb_network_title_format
import nuvio.composeapp.generated.resources.collections_editor_tmdb_person_title_format
import nuvio.composeapp.generated.resources.collections_editor_tmdb_production_title_format
import nuvio.composeapp.generated.resources.collections_editor_trakt_id_url_required
import nuvio.composeapp.generated.resources.collections_editor_trakt_input_required
import nuvio.composeapp.generated.resources.collections_editor_trakt_list_title_format
import nuvio.composeapp.generated.resources.collections_editor_trakt_load_error
import nuvio.composeapp.generated.resources.collections_editor_trakt_no_lists_found
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalUuidApi::class)
val CollectionEditorRepository: EditCollection = EditCollection(
    scope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
    newId = { Uuid.random().toString() },
    catalogs = CollectionRepository::getAvailableCatalogs,
    find = CollectionRepository::getCollection,
    add = CollectionRepository::addCollection,
    update = CollectionRepository::updateCollection,
    saveGifSettings = CollectionMobileSettingsRepository::replaceCollectionFolderGifSettings,
    listImportMetadata = TraktPublicListSourceResolver::listImportMetadata,
    searchPublicLists = TraktPublicListSourceResolver::searchPublicLists,
    trendingPublicLists = TraktPublicListSourceResolver::trendingPublicLists,
    popularPublicLists = TraktPublicListSourceResolver::popularPublicLists,
    searchTmdbCompaniesByName = TmdbCollectionSourceResolver::searchCompanies,
    searchTmdbCollectionsByName = TmdbCollectionSourceResolver::searchCollections,
    importMetadata = TmdbCollectionSourceResolver::importMetadata,
    text = { key, argument ->
        val resource = when (key) {
            CollectionEditorText.TRAKT_INPUT_REQUIRED -> Res.string.collections_editor_trakt_input_required
            CollectionEditorText.TRAKT_LOAD_ERROR -> Res.string.collections_editor_trakt_load_error
            CollectionEditorText.TRAKT_LIST_TITLE_FORMAT -> Res.string.collections_editor_trakt_list_title_format
            CollectionEditorText.RESOLVED_TRAKT_LIST -> Res.string.collections_editor_resolved_trakt_list
            CollectionEditorText.TRAKT_NO_LISTS_FOUND -> Res.string.collections_editor_trakt_no_lists_found
            CollectionEditorText.TMDB_INVALID_ID_ERROR -> Res.string.collections_editor_tmdb_invalid_id_error
            CollectionEditorText.MEDIA_MOVIES_SUFFIX -> Res.string.collections_editor_media_movies_suffix
            CollectionEditorText.MEDIA_SERIES_SUFFIX -> Res.string.collections_editor_media_series_suffix
            CollectionEditorText.TMDB_LIST_TITLE_FORMAT -> Res.string.collections_editor_tmdb_list_title_format
            CollectionEditorText.TMDB_COLLECTION_TITLE_FORMAT -> Res.string.collections_editor_tmdb_collection_title_format
            CollectionEditorText.TMDB_PRODUCTION_TITLE_FORMAT -> Res.string.collections_editor_tmdb_production_title_format
            CollectionEditorText.TMDB_NETWORK_TITLE_FORMAT -> Res.string.collections_editor_tmdb_network_title_format
            CollectionEditorText.TMDB_PERSON_TITLE_FORMAT -> Res.string.collections_editor_tmdb_person_title_format
            CollectionEditorText.TMDB_DIRECTOR_TITLE_FORMAT -> Res.string.collections_editor_tmdb_director_title_format
            CollectionEditorText.TMDB_DISCOVER -> Res.string.collections_editor_tmdb_discover
            CollectionEditorText.TMDB_LOAD_ERROR -> Res.string.collections_editor_tmdb_load_error
            CollectionEditorText.TRAKT_ID_URL_REQUIRED -> Res.string.collections_editor_trakt_id_url_required
        }
        if (argument == null) getString(resource) else getString(resource, argument)
    },
)
