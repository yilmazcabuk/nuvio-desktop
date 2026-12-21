package com.nuvio.app.features.tmdb

import com.nuvio.app.isDesktop

import co.touchlab.kermit.Logger
import com.nuvio.app.features.addons.httpGetText
import com.nuvio.app.features.details.MetaCompany
import com.nuvio.app.features.details.MetaDetails
import com.nuvio.app.features.details.MetaTrailer
import com.nuvio.app.features.details.PersonDetail
import com.nuvio.app.features.home.MetaPreview
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.getString

object TmdbMetadataService {
    private val log = Logger.withTag("TmdbMetadata")
    private val json = Json { ignoreUnknownKeys = true }

    fun cachedOriginalTitle(tmdbId: String, type: String): String? {
        val mediaType = TmdbService.normalizeMediaType(type)
        val prefix = "$tmdbId:$mediaType:"
        return synchronized(enrichmentCacheLock) {
            enrichmentCache.entries.firstOrNull { it.key.startsWith(prefix) }?.value?.originalTitle
        }
    }

    private val enrichmentCache = mutableMapOf<String, TmdbEnrichment>()
    private val enrichmentCacheLock = SynchronizedObject()
    private val episodeCache = mutableMapOf<String, Map<Pair<Int, Int>, TmdbEpisodeEnrichment>>()
    private val moreLikeThisCache = mutableMapOf<String, List<MetaPreview>>()
    private val collectionCache = mutableMapOf<String, Pair<String?, List<MetaPreview>>>()
    private val trailerCache = mutableMapOf<String, List<MetaTrailer>>()
    private val personCache = mutableMapOf<String, PersonDetail>()
    private val entityBrowseCache = mutableMapOf<String, TmdbEntityBrowseData>()
    private val entityHeaderCache = mutableMapOf<String, TmdbEntityHeader>()
    private val entityRailCache = mutableMapOf<String, List<MetaPreview>>()
    private val backdropCache = linkedMapOf<String, String?>()
    private val backdropCacheMutex = Mutex()
    private val backdropRequests = Semaphore(4)

    suspend fun fetchLocalizedBackdrop(id: String, type: String, language: String): String? =
        withContext(Dispatchers.Default) {
            val mediaType = TmdbService.normalizeMediaType(type)
            if (mediaType != "movie" && mediaType != "tv") return@withContext null
            val normalizedLanguage = normalizeTmdbLanguage(language)
            backdropRequests.withPermit {
                val tmdbId = TmdbService.ensureTmdbId(id, mediaType) ?: return@withPermit null
                val cacheKey = "$tmdbId:$mediaType:$normalizedLanguage"
                backdropCacheMutex.withLock {
                    if (backdropCache.containsKey(cacheKey)) return@withPermit backdropCache[cacheKey]
                }
                val images = fetch<TmdbImagesResponse>(
                    endpoint = "$mediaType/$tmdbId/images",
                    query = mapOf("include_image_language" to tmdbImageLanguages(normalizedLanguage)),
                ) ?: return@withPermit null
                val backdrop = buildImageUrl(
                    images.backdrops.selectBestLocalizedImagePath(normalizedLanguage),
                    "w1280",
                )
                backdropCacheMutex.withLock {
                    backdropCache[cacheKey] = backdrop
                    if (backdropCache.size > 256) backdropCache.remove(backdropCache.keys.first())
                }
                backdrop
            }
        }

    suspend fun fetchPersonDetail(
        personId: Int,
        preferCrewCredits: Boolean? = null,
    ): PersonDetail? = withContext(Dispatchers.Default) {
        val settings = TmdbSettingsRepository.snapshot()
        if (!settings.enabled) return@withContext null
        val language = normalizeTmdbLanguage(settings.language)
        val cacheKey = "$personId:${preferCrewCredits?.toString() ?: "auto"}:$language"
        personCache[cacheKey]?.let { return@withContext it }

        try {
            val (person, credits) = coroutineScope {
                val personDeferred = async {
                    fetch<TmdbPersonResponse>(
                        endpoint = "person/$personId",
                        query = mapOf("language" to language),
                    )
                }
                val creditsDeferred = async {
                    fetch<TmdbPersonCombinedCreditsResponse>(
                        endpoint = "person/$personId/combined_credits",
                        query = mapOf("language" to language),
                    )
                }
                personDeferred.await() to creditsDeferred.await()
            }

            if (person == null) return@withContext null

            val profile = person.toProfile()
            val filmography = credits.toFilmography()
            val shouldFetchEnglishPerson = profile.needsEnglishProfile(language)
            val shouldFetchEnglishCredits = filmography.needsEnglishTitles(language)

            val (englishPerson, englishCredits) = if (shouldFetchEnglishPerson || shouldFetchEnglishCredits) {
                coroutineScope {
                    val englishPersonDeferred = async {
                        if (shouldFetchEnglishPerson) {
                            runCatching {
                                fetch<TmdbPersonResponse>(
                                    endpoint = "person/$personId",
                                    query = mapOf("language" to "en"),
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                    }
                    val englishCreditsDeferred = async {
                        if (shouldFetchEnglishCredits) {
                            runCatching {
                                fetch<TmdbPersonCombinedCreditsResponse>(
                                    endpoint = "person/$personId/combined_credits",
                                    query = mapOf("language" to "en"),
                                )
                            }.getOrNull()
                        } else {
                            null
                        }
                    }
                    englishPersonDeferred.await() to englishCreditsDeferred.await()
                }
            } else {
                null to null
            }
            val detail = profile.detail(
                personId = personId,
                language = language,
                unknownName = getString(Res.string.generic_unknown),
                english = englishPerson?.toProfile(),
                credits = filmography,
                englishTitles = englishCredits.toFilmography().englishTitlesById(),
                preferCrewCredits = preferCrewCredits,
            )
            personCache[cacheKey] = detail
            detail
        } catch (e: Exception) {
            log.w(e) { "Failed to fetch person detail for $personId" }
            null
        }
    }

    suspend fun fetchEntityBrowse(
        entityKind: TmdbEntityKind,
        entityId: Int,
        sourceType: String,
        fallbackName: String? = null,
    ): TmdbEntityBrowseData? = withContext(Dispatchers.Default) {
        val settings = TmdbSettingsRepository.snapshot()
        if (!settings.enabled) return@withContext null
        val language = normalizeTmdbLanguage(settings.language)
        val normalizedSourceType = normalizeEntitySourceType(sourceType)
        val cacheKey = "${entityKind.routeValue}:$entityId:$normalizedSourceType:$language"
        entityBrowseCache[cacheKey]?.let { return@withContext it }

        val (header, rails) = coroutineScope {
            val headerDeferred = async {
                fetchEntityHeader(
                    entityKind = entityKind,
                    entityId = entityId,
                    fallbackName = fallbackName,
                    language = language,
                )
            }
            val railDeferreds = buildEntityMediaOrder(entityKind, normalizedSourceType)
                .flatMap { mediaType ->
                    TmdbEntityRailType.entries.map { railType ->
                        async {
                            val pageResult = fetchEntityRailPage(
                                entityKind = entityKind,
                                entityId = entityId,
                                mediaType = mediaType,
                                railType = railType,
                                language = language,
                                page = 1,
                            )
                            if (pageResult.items.isEmpty()) {
                                null
                            } else {
                                TmdbEntityRail(
                                    mediaType = mediaType,
                                    railType = railType,
                                    items = pageResult.items,
                                    currentPage = 1,
                                    hasMore = pageResult.hasMore,
                                )
                            }
                        }
                    }
                }
            headerDeferred.await() to railDeferreds.awaitAll().filterNotNull()
        }

        if (header == null && rails.isEmpty()) return@withContext null

        val data = TmdbEntityBrowseData(
            header = header ?: tmdbEntityHeader(
                entityId, entityKind, null, fallbackName, getString(Res.string.generic_unknown),
            ),
            rails = rails,
        )
        entityBrowseCache[cacheKey] = data
        data
    }

    suspend fun fetchEntityRailPage(
        entityKind: TmdbEntityKind,
        entityId: Int,
        mediaType: TmdbEntityMediaType,
        railType: TmdbEntityRailType,
        language: String,
        page: Int,
    ): TmdbEntityRailPageResult {
        if (!entityKind.supportsRail(mediaType)) {
            return TmdbEntityRailPageResult(items = emptyList(), hasMore = false)
        }

        val cacheKey = "${entityKind.routeValue}:$entityId:${mediaType.value}:${railType.value}:$language:page:$page"
        entityRailCache[cacheKey]?.let { cached ->
            return TmdbEntityRailPageResult(items = cached, hasMore = cached.isNotEmpty())
        }

        val voteCountFloor = railType.voteCountFloor()

        val result = try {
            val sortBy = when (mediaType) {
                TmdbEntityMediaType.MOVIE -> when (railType) {
                    TmdbEntityRailType.POPULAR -> "popularity.desc"
                    TmdbEntityRailType.TOP_RATED -> "vote_average.desc"
                    TmdbEntityRailType.RECENT -> "primary_release_date.desc"
                }
                TmdbEntityMediaType.TV -> when (railType) {
                    TmdbEntityRailType.POPULAR -> "popularity.desc"
                    TmdbEntityRailType.TOP_RATED -> "vote_average.desc"
                    TmdbEntityRailType.RECENT -> "first_air_date.desc"
                }
            }

            val endpoint = when (mediaType) {
                TmdbEntityMediaType.MOVIE -> "discover/movie"
                TmdbEntityMediaType.TV -> "discover/tv"
            }

            suspend fun loadDiscover(requestLanguage: String): TmdbDiscoverResponse? {
                val queryParams = buildMap {
                    put("language", requestLanguage)
                    put("page", page.toString())
                    put("sort_by", sortBy)
                    when (mediaType) {
                        TmdbEntityMediaType.MOVIE -> {
                            put("with_companies", entityId.toString())
                        }
                        TmdbEntityMediaType.TV -> {
                            if (entityKind == TmdbEntityKind.COMPANY) put("with_companies", entityId.toString())
                            if (entityKind == TmdbEntityKind.NETWORK) put("with_networks", entityId.toString())
                        }
                    }
                    if (voteCountFloor != null) put("vote_count.gte", voteCountFloor.toString())
                }
                return fetch<TmdbDiscoverResponse>(endpoint = endpoint, query = queryParams)
            }

            val response = loadDiscover(language)
            val candidates = response?.results.orEmpty().map { it.toCandidate() }
            val englishTitles = if (candidates.needsEnglishTitles(language)) {
                loadDiscover("en")?.results.orEmpty().map { it.toCandidate() }.englishTitlesById()
            } else {
                emptyMap()
            }
            candidates.entityRailPage(mediaType, language, englishTitles, page, response?.totalPages ?: page)
        } catch (e: Exception) {
            log.w(e) { "Failed to fetch entity rail ${railType.value}/${mediaType.value} for $entityId" }
            TmdbEntityRailPageResult(items = emptyList(), hasMore = false)
        }

        if (result.items.isNotEmpty()) {
            entityRailCache[cacheKey] = result.items
        }
        return result
    }

    private suspend fun fetchEntityHeader(
        entityKind: TmdbEntityKind,
        entityId: Int,
        fallbackName: String?,
        language: String,
    ): TmdbEntityHeader? {
        val cacheKey = "${entityKind.routeValue}:$entityId:$language:header"
        entityHeaderCache[cacheKey]?.let { return it }

        val header = try {
            when (entityKind) {
                TmdbEntityKind.COMPANY -> {
                    val body = fetch<TmdbCompanyDetailsResponse>(endpoint = "company/$entityId")
                    body?.let {
                        tmdbEntityHeader(
                            it.id, entityKind, it.name, fallbackName, getString(Res.string.generic_unknown),
                            buildImageUrl(it.logoPath, "w500"), it.originCountry, it.headquarters, it.description,
                        )
                    }
                }
                TmdbEntityKind.NETWORK -> {
                    val body = fetch<TmdbNetworkDetailsResponse>(endpoint = "network/$entityId")
                    body?.let {
                        tmdbEntityHeader(
                            it.id, entityKind, it.name, fallbackName, getString(Res.string.generic_unknown),
                            buildImageUrl(it.logoPath, "w500"), it.originCountry, it.headquarters,
                        )
                    }
                }
            }
        } catch (e: Exception) {
            log.w(e) { "Failed to fetch ${entityKind.routeValue} header for $entityId" }
            null
        } ?: fallbackName?.takeIf { it.isNotBlank() }?.let {
            TmdbEntityHeader(
                id = entityId,
                kind = entityKind,
                name = it,
                logo = null,
                originCountry = null,
                secondaryLabel = null,
                description = null,
            )
        }

        if (header != null) {
            entityHeaderCache[cacheKey] = header
        }
        return header
    }

    private val enrichmentWorkflow = EnrichMetadata(
        ensureTmdbId = TmdbService::ensureTmdbId,
        fetchEnrichment = ::fetchEnrichment,
        fetchEpisodeEnrichment = ::fetchEpisodeEnrichment,
        prefersTmdb = {
            com.nuvio.app.features.tracking.TrackingSettingsRepository.ensureLoaded()
            com.nuvio.app.features.tracking.TrackingSettingsRepository.uiState.value.moreLikeThisSource ==
                com.nuvio.app.features.trakt.MoreLikeThisSourcePreference.TMDB
        },
    )

    suspend fun enrichMeta(meta: MetaDetails, fallbackItemId: String, settings: TmdbSettings): MetaDetails =
        enrichmentWorkflow.enrichMeta(meta, fallbackItemId, settings)

    suspend fun fetchStandaloneMeta(type: String, id: String, settings: TmdbSettings): MetaDetails? =
        enrichmentWorkflow.fetchStandaloneMeta(type, id, settings)

    private suspend fun fetchEnrichment(
        tmdbId: String,
        mediaType: String,
        language: String,
        settings: TmdbSettings,
    ): TmdbEnrichment? = withContext(Dispatchers.Default) {
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val cacheKey = "$tmdbId:$mediaType:$normalizedLanguage"
        synchronized(enrichmentCacheLock) { enrichmentCache[cacheKey] }?.let { return@withContext it }

        val numericId = tmdbId.toIntOrNull() ?: return@withContext null
        val includeImageLanguage = tmdbImageLanguages(normalizedLanguage)

        val response = coroutineScope {
            val details = async {
                fetch<TmdbDetailsResponse>(
                    endpoint = "$mediaType/$numericId",
                    query = mapOf("language" to normalizedLanguage),
                )
            }
            val credits = async {
                if (mediaType == "tv") {
                    fetch<TmdbAggregateCreditsResponse>(
                        endpoint = "tv/$numericId/aggregate_credits",
                        query = mapOf("language" to normalizedLanguage),
                    )?.toStandard()
                } else {
                    fetch<TmdbCreditsResponse>(
                        endpoint = "movie/$numericId/credits",
                        query = mapOf("language" to normalizedLanguage),
                    )
                }
            }
            val images = async {
                fetch<TmdbImagesResponse>(
                    endpoint = "$mediaType/$numericId/images",
                    query = mapOf("include_image_language" to includeImageLanguage),
                )
            }
            val ageRating = async {
                val regions = when (mediaType) {
                    "tv" -> fetch<TmdbTvContentRatingsResponse>(
                        endpoint = "tv/$numericId/content_ratings",
                    )?.results.orEmpty().map { TmdbRegionalRatings(it.iso31661, listOf(it.rating)) }
                    else -> fetch<TmdbMovieReleaseDatesResponse>(
                        endpoint = "movie/$numericId/release_dates",
                    )?.results.orEmpty().map { country ->
                        TmdbRegionalRatings(country.iso31661, country.releaseDates.map { it.certification })
                    }
                }
                selectTmdbAgeRating(normalizedLanguage, regions)
            }
            val moreLikeThis = async {
                if (settings.useMoreLikeThis && (mediaType == "movie" || mediaType == "tv")) {
                    fetchMoreLikeThis(
                        tmdbId = numericId,
                        mediaType = mediaType,
                        language = normalizedLanguage,
                    )
                } else {
                    emptyList()
                }
            }
            val trailers = async {
                if (settings.useTrailers && (mediaType == "movie" || mediaType == "tv")) {
                    fetchTrailers(
                        tmdbId = numericId,
                        mediaType = mediaType,
                        language = normalizedLanguage,
                    )
                } else {
                    emptyList()
                }
            }
            Quadruple(
                first = details.await(),
                second = credits.await(),
                third = images.await(),
                fourth = EnrichmentPayload(
                    ageRating = ageRating.await(),
                    moreLikeThis = moreLikeThis.await(),
                    trailers = trailers.await(),
                ),
            )
        }

        val details = response.first ?: return@withContext null
        val members = response.second.toPeople(details)
        val images = response.third
        val englishFallbackNames = fetchEnglishFallbackNames(numericId, mediaType, normalizedLanguage, members)
        val credits = members.resolve(
            mediaType = mediaType,
            language = normalizedLanguage,
            englishNames = englishFallbackNames,
            creatorLabel = getString(Res.string.person_role_creator),
            directorLabel = getString(Res.string.person_role_director),
            writerLabel = getString(Res.string.person_role_writer),
        )
        val facts = details.toProductionFacts()
        val genres = details.genres.mapNotNull { it.name?.trim()?.takeIf(String::isNotBlank) }
        val description = details.overview?.trim()?.takeIf(String::isNotBlank)
        val enrichment = TmdbEnrichment(
            localizedTitle = facts.localizedTitle,
            originalTitle = facts.original,
            description = description,
            genres = genres,
            backdrop = buildImageUrl(details.backdropPath, "w1280"),
            logo = buildImageUrl(images?.logos.orEmpty().selectBestLocalizedImagePath(normalizedLanguage), "w500"),
            poster = buildImageUrl(details.posterPath, "w500"),
            people = credits.people,
            director = credits.directors,
            writer = credits.writers,
            releaseInfo = facts.releaseInfo,
            lastAirDate = facts.lastAirDateFor(mediaType),
            rating = details.voteAverage,
            runtimeMinutes = facts.runtimeMinutes,
            ageRating = response.fourth.ageRating,
            status = details.status?.trim()?.takeIf(String::isNotBlank),
            countries = facts.countries,
            language = details.originalLanguage?.trim()?.takeIf(String::isNotBlank),
            productionCompanies = details.productionCompanies.mapNotNull { it.toMetaCompany() },
            networks = details.networks.mapNotNull { it.toMetaCompany() },
            collectionName = details.belongsToCollection?.name?.trim()?.takeIf(String::isNotBlank),
            collectionItems = if (settings.useCollections && details.belongsToCollection?.id != null) {
                fetchCollection(
                    collectionId = details.belongsToCollection.id,
                    language = normalizedLanguage,
                ).second
            } else {
                emptyList()
            },
            moreLikeThis = response.fourth.moreLikeThis,
            trailers = response.fourth.trailers,
        )

        if (!enrichment.hasContent()) return@withContext null
        synchronized(enrichmentCacheLock) { enrichmentCache[cacheKey] = enrichment }
        enrichment
    }

    private suspend fun fetchEnglishFallbackNames(
        numericId: Int,
        mediaType: String,
        language: String,
        members: TmdbPeople,
    ): Map<Int, String> {
        if (!members.needsEnglishNames(language)) return emptyMap()

        return runCatching {
            val englishCredits = fetch<TmdbCreditsResponse>(
                endpoint = "$mediaType/$numericId/credits",
                query = mapOf("language" to "en-US"),
            )
            val englishTvDetails = if (mediaType == "tv" && members.creators.isNotEmpty()) {
                fetch<TmdbDetailsResponse>(
                    endpoint = "tv/$numericId",
                    query = mapOf("language" to "en-US"),
                )
            } else {
                null
            }
            englishCredits.toPeople(englishTvDetails).englishNamesById()
        }.getOrElse { error ->
            log.w(error) { "Failed to fetch English credits fallback for $numericId" }
            emptyMap()
        }
    }

    private suspend fun fetchEpisodeEnrichment(
        tmdbId: String,
        seasonNumbers: List<Int>,
        language: String,
    ): Map<Pair<Int, Int>, TmdbEpisodeEnrichment> = withContext(Dispatchers.Default) {
        val normalizedLanguage = normalizeTmdbLanguage(language)
        val numericId = tmdbId.toIntOrNull() ?: return@withContext emptyMap()
        val normalizedSeasons = seasonNumbers.distinct().sorted()
        if (normalizedSeasons.isEmpty()) return@withContext emptyMap()

        val cacheKey = "$numericId:${normalizedSeasons.joinToString(",")}:$normalizedLanguage"
        episodeCache[cacheKey]?.let { return@withContext it }

        val pairs = coroutineScope {
            normalizedSeasons.map { season ->
                async {
                    val details = fetch<TmdbSeasonDetailsResponse>(
                        endpoint = "tv/$numericId/season/$season",
                        query = mapOf("language" to normalizedLanguage),
                    ) ?: return@async emptyMap()

                    details.episodes
                        .mapNotNull { episode ->
                            val episodeNumber = episode.episodeNumber ?: return@mapNotNull null
                            (season to episodeNumber) to TmdbEpisodeEnrichment(
                                title = episode.name?.trim()?.takeIf(String::isNotBlank),
                                overview = episode.overview?.trim()?.takeIf(String::isNotBlank),
                                thumbnail = buildImageUrl(episode.stillPath, "w500"),
                                seasonPoster = buildImageUrl(details.posterPath, "w500"),
                                airDate = episode.airDate?.trim()?.takeIf(String::isNotBlank),
                                runtimeMinutes = episode.runtime,
                            )
                        }
                        .toMap()
                }
            }.awaitAll()
        }

        val merged = pairs.fold(emptyMap<Pair<Int, Int>, TmdbEpisodeEnrichment>()) { acc, value -> acc + value }
        if (merged.isNotEmpty()) {
            episodeCache[cacheKey] = merged
        }
        merged
    }

    private suspend inline fun <reified T> fetch(
        endpoint: String,
        query: Map<String, String> = emptyMap(),
    ): T? {
        val apiKey = TmdbSettingsRepository.effectiveApiKey().takeIf(String::isNotBlank) ?: return null
        val url = buildTmdbUrl(endpoint = endpoint, apiKey = apiKey, query = query)
        return runCatching {
            json.decodeFromString<T>(httpGetText(url))
        }.onFailure { error ->
            log.w { "TMDB request failed for $endpoint: ${error.message}" }
        }.getOrNull()
    }

    private suspend fun fetchMoreLikeThis(
        tmdbId: Int,
        mediaType: String,
        language: String,
    ): List<MetaPreview> {
        val cacheKey = "$tmdbId:$mediaType:$language:recommendations"
        moreLikeThisCache[cacheKey]?.let { return it }

        val response = fetch<TmdbRecommendationResponse>(
            endpoint = "$mediaType/$tmdbId/recommendations",
            query = mapOf("language" to language),
        ) ?: return emptyList()

        val items = response.results.map { it.toCandidate() }.recommendations(mediaType)
        moreLikeThisCache[cacheKey] = items
        return items
    }

    private suspend fun fetchCollection(
        collectionId: Int,
        language: String,
    ): Pair<String?, List<MetaPreview>> {
        val cacheKey = "$collectionId:$language:collection"
        collectionCache[cacheKey]?.let { return it }

        val response = fetch<TmdbCollectionResponse>(
            endpoint = "collection/$collectionId",
            query = mapOf("language" to language),
        ) ?: return null to emptyList()

        val items = response.parts.map { it.toCandidate() }.collectionMovies()
        val result = response.name?.trim()?.takeIf(String::isNotBlank) to items
        collectionCache[cacheKey] = result
        return result
    }

    private suspend fun fetchTrailers(
        tmdbId: Int,
        mediaType: String,
        language: String,
    ): List<MetaTrailer> {
        val cacheKey = "$tmdbId:$mediaType:$language:trailers"
        trailerCache[cacheKey]?.let { return it }

        val trailerLabel = getString(Res.string.generic_trailer)
        val result = loadTrailers(
            language = language,
            trailerLabel = trailerLabel,
            seasonCount = {
                if (mediaType == "tv") {
                    fetch<TmdbDetailsResponse>(
                        endpoint = "tv/$tmdbId",
                        query = mapOf("language" to language),
                    )?.numberOfSeasons ?: 0
                } else 0
            },
        ) { season ->
            val endpoint = if (season == null) "$mediaType/$tmdbId/videos" else "tv/$tmdbId/season/$season/videos"
            fetchTmdbVideos(endpoint, language).map { video ->
                val label = if (season == null) video.name else {
                    getString(Res.string.trailer_season_label, season, video.name.orEmpty())
                }
                video.toMetaTrailer(seasonNumber = season, displayName = label, trailerLabel = trailerLabel)
            }
        }
        trailerCache[cacheKey] = result
        return result
    }

    private suspend fun fetchTmdbVideos(
        endpoint: String,
        language: String,
    ): List<TmdbVideoResult> {
        val response = fetch<TmdbVideosResponse>(
            endpoint = endpoint,
            query = mapOf("language" to language),
        )
        return response?.results.orEmpty()
    }
}

private data class EnrichmentPayload(
    val ageRating: String?,
    val moreLikeThis: List<MetaPreview>,
    val trailers: List<MetaTrailer>,
)

private fun TmdbPersonResponse.toProfile() = TmdbPersonProfile(
    id, name, originalName, biography, birthday, deathday, placeOfBirth,
    buildImageUrl(profilePath, "w500"), knownForDepartment,
)

private fun TmdbPersonCombinedCreditsResponse?.toFilmography() = TmdbFilmography(
    cast = this?.cast.orEmpty().map { it.toCandidate() },
    crew = this?.crew.orEmpty().map { it.toCandidate() },
)

private fun TmdbPersonCreditCast.toCandidate() = TmdbTitleCandidate(
    id = id,
    title = title,
    name = name,
    originalTitle = originalTitle,
    originalName = originalName,
    mediaType = mediaType,
    poster = buildImageUrl(posterPath, "w500"),
    backdrop = buildImageUrl(backdropPath, "w780"),
    overview = overview,
    releaseDate = releaseDate,
    firstAirDate = firstAirDate,
    voteAverage = voteAverage,
    popularity = popularity,
    genreIds = genreIds.orEmpty(),
    character = character,
    hasArtwork = posterPath != null || backdropPath != null,
)

private fun TmdbPersonCreditCrew.toCandidate() = TmdbTitleCandidate(
    id = id,
    title = title,
    name = name,
    originalTitle = originalTitle,
    originalName = originalName,
    mediaType = mediaType,
    poster = buildImageUrl(posterPath, "w500"),
    backdrop = buildImageUrl(backdropPath, "w780"),
    overview = overview,
    releaseDate = releaseDate,
    firstAirDate = firstAirDate,
    voteAverage = voteAverage,
    popularity = popularity,
    hasArtwork = posterPath != null || backdropPath != null,
)

internal fun TmdbDiscoverResult.toCandidate() = TmdbTitleCandidate(
    id = id,
    title = title,
    name = name,
    originalTitle = originalTitle,
    originalName = originalName,
    poster = buildImageUrl(posterPath, "w500"),
    backdrop = buildImageUrl(backdropPath, "w780"),
    banner = buildImageUrl(backdropPath, if (isDesktop) "w1280" else "w780"),
    overview = overview,
    releaseDate = releaseDate,
    firstAirDate = firstAirDate,
)

private fun TmdbRecommendationItem.toCandidate() = TmdbTitleCandidate(
    id = id,
    title = title,
    name = name,
    originalTitle = originalTitle,
    originalName = originalName,
    mediaType = mediaType,
    poster = buildImageUrl(posterPath, "w500"),
    backdrop = buildImageUrl(backdropPath, "w780"),
    banner = buildImageUrl(backdropPath, "w1280"),
    overview = overview,
    releaseDate = releaseDate,
    firstAirDate = firstAirDate,
    voteAverage = voteAverage,
)

private fun TmdbCollectionPart.toCandidate() = TmdbTitleCandidate(
    id = id,
    title = title,
    poster = buildImageUrl(posterPath, "w500"),
    backdrop = buildImageUrl(backdropPath, "w780"),
    banner = buildImageUrl(backdropPath, "w1280"),
    overview = overview,
    releaseDate = releaseDate,
    voteAverage = voteAverage,
)

private fun TmdbCreditsResponse?.toPeople(details: TmdbDetailsResponse?): TmdbPeople = TmdbPeople(
    creators = details?.createdBy.orEmpty().map {
        TmdbCreditPerson(it.id, it.name, it.originalName, buildImageUrl(it.profilePath, "w500"))
    },
    cast = this?.cast.orEmpty().map {
        TmdbCreditPerson(it.id, it.name, it.originalName, buildImageUrl(it.profilePath, "w500"), character = it.character)
    },
    crew = this?.crew.orEmpty().map {
        TmdbCreditPerson(it.id, it.name, it.originalName, buildImageUrl(it.profilePath, "w500"), job = it.job)
    },
)

private fun TmdbDetailsResponse.toProductionFacts() = TmdbProductionFacts(
    title = title,
    name = name,
    originalTitle = originalTitle,
    originalName = originalName,
    releaseDate = releaseDate,
    firstAirDate = firstAirDate,
    lastAirDate = lastAirDate,
    runtime = runtime,
    episodeRunTime = episodeRunTime,
    productionCountries = productionCountries.map { it.iso31661 },
    originCountry = originCountry,
)

private fun buildImageUrl(path: String?, size: String): String? {
    val clean = path?.trim()?.takeIf(String::isNotBlank) ?: return null
    return "https://image.tmdb.org/t/p/$size$clean"
}

private fun TmdbCompany.toMetaCompany(): MetaCompany? {
    val name = name?.trim()?.takeIf(String::isNotBlank) ?: return null
    return MetaCompany(
        name = name,
        logo = buildImageUrl(logoPath, "w300"),
        tmdbId = id,
    )
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D,
)

@Serializable
private data class TmdbDetailsResponse(
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val title: String? = null,
    val name: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("last_air_date") val lastAirDate: String? = null,
    val status: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val runtime: Int? = null,
    @SerialName("episode_run_time") val episodeRunTime: List<Int> = emptyList(),
    @SerialName("production_countries") val productionCountries: List<TmdbProductionCountry> = emptyList(),
    @SerialName("origin_country") val originCountry: List<String> = emptyList(),
    @SerialName("original_language") val originalLanguage: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    @SerialName("created_by") val createdBy: List<TmdbCreator> = emptyList(),
    val genres: List<TmdbNamedItem> = emptyList(),
    @SerialName("production_companies") val productionCompanies: List<TmdbCompany> = emptyList(),
    val networks: List<TmdbCompany> = emptyList(),
    @SerialName("belongs_to_collection") val belongsToCollection: TmdbCollectionRef? = null,
    @SerialName("number_of_seasons") val numberOfSeasons: Int? = null,
)

@Serializable
private data class TmdbVideosResponse(
    val results: List<TmdbVideoResult> = emptyList(),
)

@Serializable
private data class TmdbVideoResult(
    val id: String? = null,
    val key: String? = null,
    val name: String? = null,
    val site: String? = null,
    val size: Int? = null,
    val type: String? = null,
    val official: Boolean? = null,
    @SerialName("published_at") val publishedAt: String? = null,
    @SerialName("iso_639_1") val iso6391: String? = null,
)

private fun TmdbVideoResult.toMetaTrailer(
    seasonNumber: Int?,
    displayName: String?,
    trailerLabel: String,
): MetaTrailer {
    val videoKey = key?.trim().orEmpty()
    val videoName = name?.trim().takeUnless { it.isNullOrBlank() } ?: trailerLabel
    val trailerId = id?.trim().takeUnless { it.isNullOrBlank() } ?: videoKey
    return MetaTrailer(
        id = trailerId,
        key = videoKey,
        name = videoName,
        site = site?.trim().takeUnless { it.isNullOrBlank() } ?: "YouTube",
        size = size,
        type = type?.trim().takeUnless { it.isNullOrBlank() } ?: trailerLabel,
        official = official == true,
        publishedAt = publishedAt,
        seasonNumber = seasonNumber,
        displayName = displayName,
        iso6391 = iso6391?.trim()?.takeIf { it.isNotBlank() },
        fromTmdb = true,
    )
}

@Serializable
private data class TmdbNamedItem(
    val name: String? = null,
)

@Serializable
private data class TmdbProductionCountry(
    @SerialName("iso_3166_1") val iso31661: String? = null,
)

@Serializable
private data class TmdbCreator(
    val name: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val id: Int? = null,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
private data class TmdbCreditsResponse(
    val cast: List<TmdbCastMember> = emptyList(),
    val crew: List<TmdbCrewMember> = emptyList(),
)

@Serializable
private data class TmdbAggregateCreditsResponse(
    val cast: List<TmdbAggregateCastMember> = emptyList(),
    val crew: List<TmdbAggregateCrewMember> = emptyList(),
) {
    fun toStandard(): TmdbCreditsResponse = TmdbCreditsResponse(
        cast = cast.map { member ->
            TmdbCastMember(
                id = member.id,
                name = member.name,
                character = member.roles.firstOrNull()?.character,
                profilePath = member.profilePath,
            )
        },
        crew = crew.flatMap { member ->
            member.jobs.map { job ->
                TmdbCrewMember(
                    id = member.id,
                    name = member.name,
                    job = job.job,
                    profilePath = member.profilePath,
                )
            }
        },
    )
}

@Serializable
private data class TmdbAggregateCastMember(
    val id: Int? = null,
    val name: String? = null,
    val roles: List<TmdbAggregateRole> = emptyList(),
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
private data class TmdbAggregateRole(
    val character: String? = null,
    @SerialName("episode_count") val episodeCount: Int? = null,
)

@Serializable
private data class TmdbAggregateCrewMember(
    val id: Int? = null,
    val name: String? = null,
    val department: String? = null,
    val jobs: List<TmdbAggregateJob> = emptyList(),
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
private data class TmdbAggregateJob(
    val job: String? = null,
    @SerialName("episode_count") val episodeCount: Int? = null,
)

@Serializable
private data class TmdbCastMember(
    val id: Int? = null,
    val name: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val character: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
private data class TmdbCrewMember(
    val id: Int? = null,
    val name: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val job: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
)

@Serializable
private data class TmdbMovieReleaseDatesResponse(
    val results: List<TmdbMovieReleaseDateCountry> = emptyList(),
)

@Serializable
private data class TmdbMovieReleaseDateCountry(
    @SerialName("iso_3166_1") val iso31661: String? = null,
    @SerialName("release_dates") val releaseDates: List<TmdbReleaseDate> = emptyList(),
)

@Serializable
private data class TmdbReleaseDate(
    val certification: String? = null,
)

@Serializable
private data class TmdbTvContentRatingsResponse(
    val results: List<TmdbTvContentRating> = emptyList(),
)

@Serializable
private data class TmdbTvContentRating(
    @SerialName("iso_3166_1") val iso31661: String? = null,
    val rating: String? = null,
)

@Serializable
private data class TmdbCompany(
    val id: Int? = null,
    val name: String? = null,
    @SerialName("logo_path") val logoPath: String? = null,
)

@Serializable
private data class TmdbCollectionRef(
    val id: Int? = null,
    val name: String? = null,
)

@Serializable
private data class TmdbRecommendationResponse(
    val results: List<TmdbRecommendationItem> = emptyList(),
)

@Serializable
private data class TmdbRecommendationItem(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("media_type") val mediaType: String? = null,
)

@Serializable
private data class TmdbCollectionResponse(
    val name: String? = null,
    val parts: List<TmdbCollectionPart> = emptyList(),
)

@Serializable
private data class TmdbCollectionPart(
    val id: Int,
    val title: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
)

@Serializable
private data class TmdbSeasonDetailsResponse(
    @SerialName("poster_path") val posterPath: String? = null,
    val episodes: List<TmdbEpisodeResponse> = emptyList(),
)

@Serializable
private data class TmdbEpisodeResponse(
    val name: String? = null,
    val overview: String? = null,
    @SerialName("still_path") val stillPath: String? = null,
    @SerialName("air_date") val airDate: String? = null,
    val runtime: Int? = null,
    @SerialName("episode_number") val episodeNumber: Int? = null,
)

// ─── Person Detail Models ───

@Serializable
private data class TmdbPersonResponse(
    val id: Int? = null,
    val name: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val biography: String? = null,
    val birthday: String? = null,
    val deathday: String? = null,
    @SerialName("place_of_birth") val placeOfBirth: String? = null,
    @SerialName("profile_path") val profilePath: String? = null,
    @SerialName("known_for_department") val knownForDepartment: String? = null,
)

@Serializable
private data class TmdbPersonCombinedCreditsResponse(
    val cast: List<TmdbPersonCreditCast> = emptyList(),
    val crew: List<TmdbPersonCreditCrew> = emptyList(),
)

@Serializable
private data class TmdbPersonCreditCast(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val character: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val popularity: Double? = null,
    @SerialName("genre_ids") val genreIds: List<Int>? = null,
)

@Serializable
private data class TmdbPersonCreditCrew(
    val id: Int = 0,
    @SerialName("media_type") val mediaType: String? = null,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    val job: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    val popularity: Double? = null,
)

// ─── Entity Browse (Company / Network) Models ───

@Serializable
private data class TmdbCompanyDetailsResponse(
    val id: Int,
    val name: String? = null,
    val description: String? = null,
    val headquarters: String? = null,
    val homepage: String? = null,
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("origin_country") val originCountry: String? = null,
)

@Serializable
private data class TmdbNetworkDetailsResponse(
    val id: Int,
    val name: String? = null,
    val headquarters: String? = null,
    val homepage: String? = null,
    @SerialName("logo_path") val logoPath: String? = null,
    @SerialName("origin_country") val originCountry: String? = null,
)

@Serializable
private data class TmdbDiscoverResponse(
    val page: Int? = null,
    val results: List<TmdbDiscoverResult> = emptyList(),
    @SerialName("total_pages") val totalPages: Int? = null,
    @SerialName("total_results") val totalResults: Int? = null,
)

@Serializable
internal data class TmdbDiscoverResult(
    val id: Int,
    val title: String? = null,
    val name: String? = null,
    @SerialName("original_title") val originalTitle: String? = null,
    @SerialName("original_name") val originalName: String? = null,
    @SerialName("poster_path") val posterPath: String? = null,
    @SerialName("backdrop_path") val backdropPath: String? = null,
    val overview: String? = null,
    @SerialName("release_date") val releaseDate: String? = null,
    @SerialName("first_air_date") val firstAirDate: String? = null,
    @SerialName("vote_average") val voteAverage: Double? = null,
    @SerialName("vote_count") val voteCount: Int? = null,
)
