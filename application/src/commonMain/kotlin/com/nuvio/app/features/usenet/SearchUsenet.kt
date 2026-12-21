package com.nuvio.app.features.usenet

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ChannelResult
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.selects.select
import kotlinx.coroutines.withTimeoutOrNull

/** Combines concurrent indexer results with delayed metadata, keeping each failure local. */
class SearchUsenet<I : ReleaseIndexer>(
    private val client: UsenetReleaseSearch<I>,
    private val metadata: UsenetMetadataSource,
    private val matcher: MatchUsenetReleases,
    private val day: (String) -> Long?,
    private val now: () -> Long,
    private val logger: (String) -> Unit = {},
    private val countSearch: (I, ContentKind, Result<List<UsenetRelease>>) -> Unit = { _, _, _ -> },
) {
    suspend fun search(
        config: UsenetSearchSettings<I>,
        request: UsenetSearchRequest,
        lookupId: String,
        outcome: (UsenetRelease) -> ListedOutcome = { ListedOutcome() },
        failure: suspend (I, Throwable) -> Unit,
        showPage: suspend (UsenetSearchPage) -> Unit,
    ) {
        val series = request.series
        coroutineScope {
            // A failed child would cancel this scope; keep lookup failures per indexer.
            // A series' TMDB id and details, asked for once: its metadata and its seasons' episode counts
            // read them. Null when its TMDB id could not be looked up.
            val seriesLookup = if (!series) null else async {
                try { metadata.series(request.tmdbId, lookupId) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
            // Results are checked against the title's names and year, asked for alongside the indexers.
            val titleLookup = async {
                try {
                    val details = seriesLookup?.await()
                    metadata.title(request.imdbId, request.tmdbId, lookupId, series, details).let { found ->
                        val namesakes = found.title?.let { title ->
                            namesakes(found.sameTitleSeries, title, found.tmdbId, request.season, request.episode)
                        }
                        request.copy(imdbId = found.imdbId, tmdbId = found.tmdbId, tvdbId = found.tvdbId,
                            title = found.title, originalTitle = found.originalTitle,
                            otherTitles = found.otherTitles, year = found.year,
                            seasonYear = details?.seasonYear(request.season), lastYear = found.lastYear,
                            countries = found.countries, votes = found.votes,
                            namesakes = namesakes?.others, episodeFacts = namesakes?.episode)
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            }
            // A series' metadata, once it came within a few seconds: it tells the series' releases from
            // another series' of its name. Like the episode counts, the list never waits for it, and is
            // arranged again when it comes.
            val seriesFacts = MutableStateFlow<UsenetSearchRequest?>(null)
            val factsLookup = if (!series) null else launch {
                withTimeoutOrNull(ID_CHECK_WAIT_MS) { titleLookup.await() }?.let { seriesFacts.value = it }
            }
            val releases = mutableListOf<UsenetRelease>()
            // Each season's episode count lets season packs be filtered and sorted by their size per
            // episode. The show's seasons are read once the first pack shows up, and the list never
            // waits for them.
            val seasonEpisodes = MutableStateFlow<Map<Int, Int>?>(null)
            val seasonLookup = if (seriesLookup == null) null else launch(start = CoroutineStart.LAZY) {
                val counts = withTimeoutOrNull(SEASON_LOOKUP_TIMEOUT_MS) { seriesLookup.await()?.episodeCounts }
                seasonEpisodes.value = counts
            }
            // A series' releases its names leave to it, once its metadata is known.
            fun ofSeries(found: List<UsenetRelease>): List<UsenetRelease> = seriesFacts.value?.let {
                matcher.withoutNamesakeReleases(it, matcher.seriesResultsOf(it, found))
            } ?: found
            fun seasonCounts(): Map<Int, Int>? = seasonEpisodes.value
            fun outcomes(): Map<String, ListedOutcome> = releases.associate { it.nzbUrl to outcome(it) }
            // Releases that already failed for good with these providers go last, still selectable;
            // ones that played recently go first when chosen.
            fun arranged(outcomes: Map<String, ListedOutcome>): List<UsenetRelease> {
                val ranks = outcomes.mapValues { (_, it) ->
                    usenetOutcomeRank(it.failed || it.sibling?.blank == true, it.played, config.availableFirst)
                }
                // Across indexers: one indexer's release named with a newer series' year tells another's bare names apart.
                val ofSeries = ofSeries(releases)
                val listed = if (config.hideDuplicates) {
                    matcher.deduplicateReleases(ofSeries, config, now(), seasonEpisodes = seasonCounts(), series = series)
                } else {
                    ofSeries
                }
                return matcher.rankReleases(listed, config, now(), seasonEpisodes = seasonCounts(), series = series) {
                    ranks[it.nzbUrl] ?: 1
                }
            }
            val tiers = config.indexers.searchTiers(config.indexerFallback)
            for (tier in tiers) {
                val results = Channel<Pair<I, Result<List<UsenetRelease>>>>(Channel.UNLIMITED)
                val jobs = tier.map { indexer ->
                    launch {
                        val result = try {
                            val caps = client.capabilities(indexer)
                            val canSearchId = client.byId(indexer, request, caps) != null
                            val search = if (canSearchId) request else titleLookup.await() ?: error("Metadata unavailable")
                            // Without the ids or title TMDB gives, such an indexer cannot be asked at all:
                            // that is a failure to show, not a search that found nothing.
                            if (!canSearchId && client.byId(indexer, search, caps) == null) {
                                error("Metadata unavailable")
                            }
                            val fetchLimit = config.indexerResults(indexer)
                            // A series' results, found by ID or by title, are checked as found when its
                            // metadata is already known, so that results of another series alone are
                            // asked again by title; a movie's title results were checked by the search,
                            // which had its year.
                            val seriesCheck: suspend (List<UsenetRelease>) -> List<UsenetRelease> = {
                                seriesChecked(indexer, it, seriesFacts.value ?: titleLookup.takeIf { m -> m.isCompleted }?.await())
                            }
                            val found = client.search(indexer, search, caps, fetchLimit).let {
                                when {
                                    series -> seriesCheck(it)
                                    canSearchId -> confirmed(indexer, it) { titleLookup.await() }
                                    else -> it
                                }
                            }
                            Result.success(
                                if (found.isEmpty()) {
                                    askAgain(indexer, search, caps, fetchLimit, seriesCheck.takeIf { series }) { titleLookup.await() }
                                        ?: found
                                } else found,
                            )
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { Result.failure(e) }
                        countSearch(indexer, if (series) ContentKind.SHOW else ContentKind.MOVIE, result)
                        results.send(indexer to result)
                    }
                }
                launch { jobs.joinAll(); results.close() }
                val tierStarted = now()
                fun log(message: String) = runCatching {
                    logger("${now() - tierStarted}ms $message")
                }
                suspend fun show(loading: Boolean) {
                    val outcomes = outcomes()
                    val arranged = arranged(outcomes)
                    log("show ${arranged.size} results")
                    showPage(UsenetSearchPage(arranged, outcomes, seasonCounts(), loading))
                }
                // The list appears whole once every indexer answered, unless one is slow: after a short
                // wait it shows what came and fills in from there. Progressive results show each answer.
                val wait = if (config.progressiveResults) null else async { delay(COMPLETE_RESULTS_WAIT_MS) }
                var waiting = wait != null
                var lookupShown = false
                var factsShown = false
                // Whether the series' metadata, now known, takes releases off the list.
                fun factsChangeList() = ofSeries(releases).size != releases.size
                while (true) {
                    val event = select<Any> {
                        results.onReceiveCatching { it }
                        if (waiting) wait?.onAwait { WAIT_OVER }
                        // Arranged again once the episode count came, if the list is already shown.
                        if (!lookupShown && seasonLookup?.isActive == true) seasonLookup.onJoin { SEASON_COUNTED }
                        // And once the series' metadata came, if it takes releases off the shown list.
                        if (!factsShown && factsLookup?.isActive == true) factsLookup.onJoin { SERIES_KNOWN }
                    }
                    if (event === WAIT_OVER) {
                        log("wait over")
                        waiting = false
                        show(loading = true)
                        continue
                    }
                    if (event === SEASON_COUNTED) {
                        lookupShown = true
                        if (!waiting && seasonEpisodes.value != null) show(loading = true)
                        continue
                    }
                    if (event === SERIES_KNOWN) {
                        factsShown = true
                        if (!waiting && factsChangeList()) show(loading = true)
                        continue
                    }
                    @Suppress("UNCHECKED_CAST")
                    val received = event as ChannelResult<Pair<I, Result<List<UsenetRelease>>>>
                    val (indexer, result) = received.getOrNull() ?: break
                    log("${indexer.name} answered: ${result.getOrNull()?.size ?: "failed"}")
                    if (result.isFailure) {
                        failure(indexer, requireNotNull(result.exceptionOrNull()))
                    } else {
                        releases += result.getOrThrow()
                        if (releases.any { it.packSeasons.isNotEmpty() }) seasonLookup?.start()
                        if (!waiting) show(loading = true)
                    }
                }
                wait?.cancel()
                // Every indexer answered before the episode count or the series' metadata: the list is
                // shown, and arranged again when they come within their few seconds.
                val countPending = !lookupShown && seasonLookup?.isActive == true
                val factsPending = !factsShown && factsLookup?.isActive == true
                if (countPending || factsPending) {
                    show(loading = true)
                    if (countPending) seasonLookup.join()
                    if (factsPending) factsLookup.join()
                }
                val last = tier === tiers.last()
                val found = arranged(outcomes()).isNotEmpty()
                show(loading = !last && !found)
                // A lower priority is searched only when this one listed nothing; after the last, nothing is.
                if (last || found) break
            }
            titleLookup.cancel()
            seriesLookup?.cancel()
            factsLookup?.cancel()
            seasonLookup?.cancel()
        }
    }

    /**
     * Asks again when a search found nothing: by title after an ID search (some indexers have thin
     * ID coverage), then by the original title, under which foreign releases are often posted.
     * Each attempt is made only when the ones before it found nothing, after [check]. Null when none found anything.
     */
    private suspend fun askAgain(indexer: I, searched: UsenetSearchRequest, caps: NewznabCapabilities,
        results: Int, check: (suspend (List<UsenetRelease>) -> List<UsenetRelease>)? = null,
        metadata: suspend () -> UsenetSearchRequest?): List<UsenetRelease>? {
        val byId = client.byId(indexer, searched, caps) ?: return null
        val byTitle = (metadata() ?: return null).copy(imdbId = null, tmdbId = null, tvdbId = null)
        val attempts = listOfNotNull(
            byTitle.takeIf { byId },
            // Indexers search Latin text; an original title in another script would find nothing.
            byTitle.originalTitle?.takeIf { matcher.hasLatinLetter(it) }
                ?.let { byTitle.copy(title = it, originalTitle = byTitle.title) },
        )
        for (attempt in attempts) {
            if (client.byId(indexer, attempt, caps) == null) continue
            val found = try { client.search(indexer, attempt, caps, results).let { check?.invoke(it) ?: it } }
            catch (e: CancellationException) { throw e }
            catch (e: IndexerCooldownException) { throw e }
            // The first search succeeded; a failed later attempt only means nothing more was found.
            catch (_: Exception) { continue }
            if (found.isNotEmpty()) return found
        }
        return null
    }

    /**
     * A series' releases that their names leave to it rather than to another series of its name,
     * when its metadata, [series], is known; otherwise all of them.
     */
    private fun seriesChecked(indexer: I, releases: List<UsenetRelease>,
        series: UsenetSearchRequest?): List<UsenetRelease> {
        if (releases.isEmpty() || series == null) return releases
        return matcher.seriesResultsOf(series, releases).also { kept ->
            if (kept.size < releases.size) runCatching {
                logger("${indexer.name}: ${releases.size - kept.size} results of another series")
            }
        }
    }

    /** The other series of a series' name, and the series' searched episode when they have one to tell it from. */
    private class Namesakes(val others: List<UsenetNamesake>, val episode: UsenetEpisodeFacts?)

    /**
     * The other series of [title] among those TMDB found by it ([found]), its own TMDB [id] left out;
     * null when TMDB did not answer. Episode [season]x[episode] of the known ones is looked up with
     * the series' own, briefly: their air days and names tell whose a release name without a year is.
     */
    private suspend fun namesakes(found: List<UsenetTitledSeries>?, title: String, id: String?, season: Int?,
        episode: Int?): Namesakes? = coroutineScope {
        val others = found?.filter {
            it.tmdbId != id && (matcher.sameName(it.name, title) || matcher.sameName(it.originalName, title))
        } ?: return@coroutineScope null
        val known = others.filter { it.votes >= matcher.MIN_NAMESAKE_VOTES }
            .sortedByDescending { it.votes }.take(MAX_NAMESAKE_EPISODES).map { it.tmdbId }
        val episodes = if (id == null || season == null || episode == null || known.isEmpty()) emptyMap()
            else withTimeoutOrNull(NAMESAKE_EPISODE_WAIT_MS) {
                (known + id).map { show -> async { show to episodeFacts(show, season, episode) } }.awaitAll().toMap()
            }.orEmpty()
        Namesakes(others.map { UsenetNamesake(it.year, it.countries, it.votes, episodes[it.tmdbId]) }, episodes[id])
    }

    /** Episode [season]x[episode] of series [id]; null when it has none or TMDB did not answer. */
    private suspend fun episodeFacts(id: String, season: Int, episode: Int): UsenetEpisodeFacts? = try {
        metadata.episode(id, season, episode)?.let { found ->
            val aired = found.airDate?.let(day)
            UsenetEpisodeFacts(aired, found.name?.takeIf { it.isNotBlank() })
        }
    } catch (e: CancellationException) { throw e }
    catch (_: Exception) { null }

    /**
     * A movie's ID results that its names and year confirm, once its metadata comes within
     * [ID_CHECK_WAIT_MS] of the indexer's answer; without it, the indexer's tags are trusted.
     */
    private suspend fun confirmed(indexer: I, releases: List<UsenetRelease>,
        metadata: suspend () -> UsenetSearchRequest?): List<UsenetRelease> {
        if (releases.isEmpty()) return releases
        val movie = withTimeoutOrNull(ID_CHECK_WAIT_MS) { metadata() } ?: return releases
        return matcher.idResultsOf(movie, releases).also { kept ->
            if (kept.size < releases.size) runCatching {
                logger("${indexer.name}: ${releases.size - kept.size} ID results of another film")
            }
        }
    }

    companion object {
        private val WAIT_OVER = Any()
        private val SEASON_COUNTED = Any()
        private val SERIES_KNOWN = Any()
        /** How long a search may use for a season's episode count; the list never waits for it. */
        private const val SEASON_LOOKUP_TIMEOUT_MS = 3_000L
        /**
         * How long a movie's ID results wait for its metadata before they are listed unchecked, and
         * how long a series' list may change once its metadata comes.
         */
        private const val ID_CHECK_WAIT_MS = 3_000L
        /** How many of a series' namesakes, the best known first, have their episode looked up. */
        private const val MAX_NAMESAKE_EPISODES = 3
        /** How long a series' metadata waits for its namesakes' episodes, within [ID_CHECK_WAIT_MS]. */
        private const val NAMESAKE_EPISODE_WAIT_MS = 1_500L
        /** How long a search waits for every indexer before it shows what came. */
        const val COMPLETE_RESULTS_WAIT_MS = 5_000L
    }
}
