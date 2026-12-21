package com.nuvio.app.features.usenet

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

data class IndexerMatches(val releases: List<UsenetRelease>, val byId: Boolean)

/** Episode pages and season packs run concurrently. Either can supply usable matches if the other fails. */
suspend fun searchEpisodeAndSeason(
    request: UsenetSearchRequest,
    matcher: MatchUsenetReleases,
    season: suspend () -> List<UsenetRelease>,
    episode: suspend () -> IndexerMatches?,
): List<UsenetRelease> = coroutineScope {
    val packs = async {
        try {
            Result.success(season().filter { matcher.matches(it, request, idSearch = true, requireNumbering = true) })
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
    }
    val episodes = try {
        val matches = episode() ?: return@coroutineScope packs.await().getOrThrow()
        matches.releases.filter { matcher.matches(it, request, matches.byId) }
    } catch (e: CancellationException) { throw e }
    catch (e: Exception) { return@coroutineScope packs.await().getOrNull()?.takeIf { it.isNotEmpty() } ?: throw e }
    (episodes + packs.await().getOrDefault(emptyList())).distinctBy { it.nzbUrl }
}
