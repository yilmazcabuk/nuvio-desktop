package com.nuvio.app.features.usenet

import com.nuvio.app.features.streams.epochMs
import io.ktor.http.URLBuilder
import io.ktor.http.Url

/** [items] counts the page's items, usable or not; [total] is null when the indexer reports none. */
internal data class NewznabPage(val releases: List<UsenetRelease>, val total: Int? = null, val items: Int = releases.size)

/** Protocol functions are independent of the platform and never include credentials in errors. */
internal object NewznabProtocol : MatchUsenetReleases(
    UsenetText::decomposed, UsenetText::composed, UsenetText::isLatinLetter, StreamRankingEngines::get,
) {
    fun apiUrl(indexer: UsenetIndexer, action: String): URLBuilder = URLBuilder(endpointOf(indexer))
        .setQueryParameter("apikey", indexer.apiKey)
        .setQueryParameter("t", action).setQueryParameter("o", "xml")

    private fun endpointOf(indexer: UsenetIndexer): Url =
        requireNotNull(httpUrlOrNull(indexer.endpoint)) { "Invalid indexer endpoint" }

    /** [wholeSeason] drops the episode from an ID search so one request covers a season. */
    fun searchUrl(indexer: UsenetIndexer, request: UsenetSearchRequest,
        caps: NewznabCapabilities, offset: Int = 0, wholeSeason: Boolean = false): Url? {
        val params = if (request.series) caps.tvParams else caps.movieParams
        val builder = apiUrl(indexer, if (request.series) "tvsearch" else "movie")
        val lookup = lookup(request, caps, wholeSeason) ?: return null
        val idParam = lookup.id
        if (idParam != null) {
            builder.setQueryParameter(idParam.first, idParam.second)
        } else {
            if (lookup.generalSearch) builder.setQueryParameter("t", "search")
            builder.setQueryParameter("q", requireNotNull(lookup.title))
            if (!request.series && request.year != null && "year" in params) {
                builder.setQueryParameter("year", request.year.toString())
            }
        }
        if (request.series) {
            if ("season" in params) builder.setQueryParameter("season", request.season.toString())
            if ("ep" in params && !wholeSeason) builder.setQueryParameter("ep", request.episode.toString())
        }
        return builder.setQueryParameter("cat", if (request.series) "5000" else "2000")
            .setQueryParameter("limit", caps.limit.coerceIn(1, 100).toString())
            .setQueryParameter("offset", offset.toString()).build()
    }

    /** Whether [url] names the content by id rather than by title. */
    fun isIdSearch(url: Url) = ID_PARAMS.any { url.queryParameter(it) != null }

    private val ID_PARAMS = listOf("imdbid", "tvdbid", "tmdbid")

    fun capabilities(xml: String): NewznabCapabilities {
        val root = document(xml)
        require(root.localName == "caps") { "Invalid indexer capabilities response" }
        fun params(tag: String): Set<String> {
            val element = root.elementsNamed(tag).firstOrNull() ?: return emptySet()
            if (element.attribute("available") != "yes") return emptySet()
            return element.attribute("supportedParams").split(',').map { it.trim().lowercase() }.toSet()
        }
        val limits = root.elementsNamed("limits").firstOrNull()
        val search = root.elementsNamed("search").firstOrNull()
        return NewznabCapabilities(params("movie-search"), params("tv-search"),
            search?.attribute("available") == "yes",
            limits?.attribute("max")?.toIntOrNull()?.coerceIn(1, 100) ?: 100)
    }

    fun releases(xml: String, indexer: UsenetIndexer): NewznabPage {
        val root = document(xml)
        require(root.localName == "rss") { "Invalid indexer search response" }
        val items = root.elementsNamed("item")
        val endpoint = endpointOf(indexer)
        val results = items.mapNotNull { item ->
            fun text(tag: String) = item.elementsNamed(tag).firstOrNull()?.textContent?.trim().orEmpty()
            val attributes = item.elementsLocallyNamed("attr").associate { attr ->
                attr.attribute("name").lowercase() to attr.attribute("value")
            }
            val enclosures = item.elementsNamed("enclosure")
            val enclosure = enclosures.firstOrNull { it.attribute("type").contains("nzb", ignoreCase = true) }
            val download = enclosure?.attribute("url")?.takeIf { it.isNotBlank() }
                ?: text("link").takeIf { it.isNotBlank() && enclosures.isEmpty() } ?: return@mapNotNull null
            val url = endpoint.resolveLink(download) ?: return@mapNotNull null
            val title = text("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val published = listOfNotNull(attributes["usenetdate"], text("pubDate")).firstNotNullOfOrNull(NewznabDates::parse) ?: 0
            UsenetRelease(title, url,
                (attributes["size"]?.toLongOrNull() ?: enclosure?.attribute("length")?.toLongOrNull() ?: 0).coerceAtLeast(0),
                published, indexer.id, indexer.name, attributes["password"]?.lowercase() in setOf("1", "2", "true", "yes"))
        }
        val response = root.elementsLocallyNamed("response").firstOrNull()
        return NewznabPage(results, response?.attribute("total")?.toIntOrNull(), items.size)
    }

    fun withoutDuplicates(releases: List<UsenetRelease>, config: UsenetSourceConfiguration,
        now: Long = epochMs(), seasonEpisodes: Map<Int, Int>? = null, series: Boolean = false): List<UsenetRelease> =
        super.deduplicateReleases(releases, config, now, seasonEpisodes, series)

    fun arrange(releases: List<UsenetRelease>, config: UsenetSourceConfiguration,
        now: Long = epochMs(), seasonEpisodes: Map<Int, Int>? = null, series: Boolean = false,
        rank: (UsenetRelease) -> Int = { 0 }): List<UsenetRelease> =
        super.rankReleases(releases, config, now, seasonEpisodes, series, rank)

    private fun document(xml: String): UsenetXmlElement {
        require(!xml.contains("<!DOCTYPE", true) && !xml.contains("<!ENTITY", true)) { "Invalid indexer XML" }
        val root = UsenetXml.parse(xml)
        if (root.localName == "error") {
            val code = root.attribute("code")
            if (code in setOf("429", "500", "501")) throw NewznabQuotaException()
            if (code in setOf("100", "101", "102")) throw NewznabAuthException()
            if (code in setOf("200", "201", "202", "203")) throw NewznabUnsupportedSearchException()
            error("Indexer returned an API error")
        }
        return root
    }

    /**
     * Checks the answer to a key check's search. Results accept the key, and so does a search refused
     * only for its parameters (Newznab 200-203). Anything else, such as a login page, fails.
     */
    fun requireSearchAnswer(xml: String) {
        val root = try { document(xml) } catch (_: NewznabUnsupportedSearchException) { return }
        require(root.localName == "rss") { "Invalid indexer search response" }
    }

    /** Some indexers pair an HTTP error status with a Newznab quota or authentication error document. */
    fun throwIfKnownError(xml: String) {
        try { document(xml) }
        catch (e: NewznabQuotaException) { throw e }
        catch (e: NewznabAuthException) { throw e }
        catch (_: Exception) { }
    }
}

/** The indexer reported its request or download quota as spent (Newznab 429/500/501). */
internal class NewznabQuotaException : IllegalStateException("Indexer rate limit reached")

/** The indexer accepted the request but not its search parameters (Newznab 200-203). */
internal class NewznabUnsupportedSearchException : IllegalStateException("Indexer does not support this search")

/** The indexer rejected the API key or account (Newznab 100-102). */
internal class NewznabAuthException : IllegalStateException("Indexer authentication failed")
