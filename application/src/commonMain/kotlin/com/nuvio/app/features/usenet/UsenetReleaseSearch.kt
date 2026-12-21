package com.nuvio.app.features.usenet

/** The TMDB lookups a search makes; tests replace them. */
interface UsenetMetadataSource {
    /** [details], a series', give its names and years; a movie's are looked up here. */
    suspend fun title(imdbId: String?, tmdbId: String?, videoId: String, series: Boolean,
        details: UsenetSeriesDetails? = null): UsenetTitleMetadata

    /** A series' TMDB id and details, read once for its metadata and its seasons' episode counts. */
    suspend fun series(tmdbId: String?, videoId: String): UsenetSeriesDetails?

    /** Episode [season]x[episode] of series [tmdbId]; null when it has none or TMDB did not answer. */
    suspend fun episode(tmdbId: String, season: Int, episode: Int): UsenetEpisodeSummary? = null
}

/** Requests to an indexer are paused until [until] because it reported a limit. */
class IndexerCooldownException(val until: Long) : IllegalStateException("Indexer limit reached")

interface UsenetReleaseSearch<I : ReleaseIndexer> {
    suspend fun capabilities(indexer: I, live: Boolean = false): NewznabCapabilities

    /** True for ID, false for title, null when this indexer cannot be queried. */
    fun byId(indexer: I, request: UsenetSearchRequest, caps: NewznabCapabilities): Boolean?

    suspend fun search(indexer: I, request: UsenetSearchRequest, caps: NewznabCapabilities,
        results: Int = DEFAULT_FETCH_RESULTS): List<UsenetRelease>
}

data class UsenetSearchPage(
    val releases: List<UsenetRelease>,
    val outcomes: Map<String, ListedOutcome>,
    val seasonEpisodes: Map<Int, Int>?,
    val loading: Boolean,
)
