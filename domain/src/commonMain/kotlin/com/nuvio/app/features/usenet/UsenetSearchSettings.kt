package com.nuvio.app.features.usenet

/** What a title search needs from TMDB: names, year and the series' TVDB id. */
data class UsenetTitleMetadata(
    val imdbId: String? = null,
    val tmdbId: String? = null,
    val tvdbId: String? = null,
    val title: String? = null,
    /** Set when it differs from [title]. */
    val originalTitle: String? = null,
    /** A movie's alternative titles and translations; null unless both lists came. */
    val otherTitles: List<String>? = null,
    val year: Int? = null,
    /** The year a series last aired; release names give its years. */
    val lastYear: Int? = null,
    /** A series' origin countries (US, GB), which some release names give, as in The.Office.US. */
    val countries: Set<String> = emptySet(),
    /** A series' vote count, which another series of its name is weighed against. */
    val votes: Int? = null,
    /** The series TMDB finds by a series' title, itself among them; null when TMDB did not answer. */
    val sameTitleSeries: List<UsenetTitledSeries>? = null,
)

/** A series TMDB found by a title: its id, names, first air year, origin countries and vote count. */
data class UsenetTitledSeries(
    val tmdbId: String,
    val name: String? = null,
    val originalName: String? = null,
    val year: Int? = null,
    val countries: Set<String> = emptySet(),
    val votes: Int = 0,
)

/**
 * A series' TMDB id and details, read once per search: its metadata and its seasons' episode
 * counts both come from them. The details are empty when TMDB did not give them.
 */
data class UsenetSeriesDetails(
    val tmdbId: String,
    val name: String? = null,
    val originalName: String? = null,
    val firstAirDate: String? = null,
    val lastAirDate: String? = null,
    val countries: Set<String> = emptySet(),
    val votes: Int? = null,
    val seasons: List<UsenetSeasonSummary> = emptyList(),
) {
    /** Each season's episode count, for a season pack's size per episode; null when unknown. */
    val episodeCounts: Map<Int, Int>?
        get() = seasons.mapNotNull { season -> season.episodes?.takeIf { it > 0 }?.let { season.number to it } }
            .toMap().takeIf { it.isNotEmpty() }

    /** The year [season] first aired; null when unknown. */
    fun seasonYear(season: Int?): Int? = seasons.firstOrNull { it.number == season }?.airDate?.take(4)?.toIntOrNull()
}

data class UsenetSeasonSummary(val number: Int, val episodes: Int? = null, val airDate: String? = null)

/** An episode as TMDB gives it: its air day (yyyy-MM-dd) and its name; each null when unknown. */
data class UsenetEpisodeSummary(val airDate: String? = null, val name: String? = null)

/** How another episode of the same upload last went: [episode] failed, or played. */
data class SiblingOutcome(val episode: Int, val failed: Boolean, val blank: Boolean = false)

/** How a release last went with the current providers: it failed for good, or it played recently. */
data class ReleaseOutcome(val failed: Boolean = false, val played: Boolean = false)

/** How a listed release, and its upload's other episodes, last went. */
data class ListedOutcome(
    val failed: Boolean = false,
    val played: Boolean = false,
    val sibling: SiblingOutcome? = null,
)

interface UsenetSearchSettings<I : ReleaseIndexer> : UsenetReleaseFilters {
    override val indexers: List<I>
    val providers: List<UsenetProviderDetails>
    val enabled: Boolean
    val maxResults: Int
    val indexerResultsLimit: Int
    val indexerFallback: Boolean
    val hideDuplicates: Boolean
    val availableFirst: Boolean
    val progressiveResults: Boolean

    val ready: Boolean get() = enabled && providers.any { it.enabled } && indexers.any { it.enabled }

    /** Has a provider and an indexer, so it can be switched on. */
    val configured: Boolean get() = providers.isNotEmpty() && indexers.isNotEmpty()

    /** How many results are listed. */
    override val resultLimit: Int get() = if (maxResults == 0) Int.MAX_VALUE else maxResults

    /**
     * Resolves the global fallback. Auto requests at least 200, increasing with the display limit;
     * with an unlimited display it requests [MAX_FETCH_RESULTS].
     */
    val indexerResults: Int get() = when {
        indexerResultsLimit in 1..MAX_FETCH_RESULTS -> indexerResultsLimit
        maxResults == 0 -> MAX_FETCH_RESULTS
        else -> maxOf(DEFAULT_FETCH_RESULTS, maxResults)
    }

    /** Zero means unlimited fetching, independently of how many results are listed. */
    fun indexerResults(indexer: I): Int = indexer.fetchResultsLimit ?: indexerResults
}

const val DEFAULT_FETCH_RESULTS = 200
