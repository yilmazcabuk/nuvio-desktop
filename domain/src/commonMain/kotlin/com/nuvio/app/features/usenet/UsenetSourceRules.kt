package com.nuvio.app.features.usenet

interface UsenetProviderDetails {
    val id: String
    val name: String
    val host: String
    val port: Int
    val username: String
    val password: String
    val connections: Int
    val enabled: Boolean
    val priority: Int
}

interface ReleaseIndexer : UsenetSearchIndexer {
    val id: String
    val apiUrl: String
    val apiPath: String
    val fetchResultsLimit: Int?
}

interface UsenetReleaseFilters {
    val indexers: List<ReleaseIndexer>
    val excludeLowQuality: Boolean
    val excludeFullDisc: Boolean
    val minResolution: Int
    val maxSizeGb: Int
    val maxAgeDays: Int
    val ranking: StreamRankingSettings
    val resultLimit: Int
    val sort: UsenetSort
}

/** 1 is the highest priority. */
val USENET_PRIORITIES = 1..5

const val MAX_SEARCH_RESULTS = 500
const val MAX_FETCH_RESULTS = 1000

/** A host name, an IPv4 address or an IPv6 address, bracketed or not. */
fun isValidHost(host: String): Boolean {
    val bare = host.removeSurrounding("[", "]")
    if (bare.isEmpty() || bare.length > 253) return false
    if (bare.contains(':')) return IPV6.matches(bare)
    // A fully qualified name may end with a dot, as java.net.URI and OkHttp accept.
    return bare.removeSuffix(".").split('.').all { label -> label.isNotEmpty() && label.length <= 63 && HOST_LABEL.matches(label) }
}

private val HOST_LABEL = Regex("[\\p{L}\\p{N}_-]+")
private val IPV6 = Regex("[0-9A-Fa-f:.]+(%[\\w.]+)?")

fun UsenetProviderDetails.validateProvider() {
    require(name.isNotBlank() && host.isNotBlank()) { "Name and server host are required" }
    require(port in 1..65535 && connections in 1..4096) { "Invalid port or connection limit" }
    require(priority in USENET_PRIORITIES) { "Invalid priority" }
    require(!host.contains(Regex("[\\s/@?#]"))) { "Enter a server host without a URL or port" }
    require(!username.contains(':') && !(username + password).contains(Regex("[\\r\\n\\u0000]"))) {
        "Invalid provider credentials"
    }
    require(isValidHost(host)) { "Enter a valid server host" }
}

fun ReleaseIndexer.validateIndexer(urlValid: Boolean, hasCredentials: Boolean) {
    require(name.isNotBlank() && urlValid) { "A name and valid HTTP(S) API URL are required" }
    require(priority in USENET_PRIORITIES) { "Invalid priority" }
    require(fetchResultsLimit?.let { it in 0..MAX_FETCH_RESULTS } != false) {
        "Invalid fetch limit"
    }
    require(!apiPath.contains(Regex("[?#\\\\\\s]")) && apiPath.split('/').none { it == "." || it == ".." }) {
        "Enter an API path such as /api"
    }
    require(!hasCredentials && !apiUrl.contains('#')) {
        "Use an API URL without user credentials or a fragment"
    }
}

fun <I : ReleaseIndexer> UsenetReleaseFilters.validateLimits(
    providers: List<UsenetProviderDetails>,
    indexers: List<I>,
    addonsAboveCount: Int,
    maxResults: Int,
    indexerResultsLimit: Int,
    validateIndexer: (I) -> Unit,
) {
    require(providers.size <= 64 && indexers.size <= 20) { "Too many providers or indexers" }
    require((addonsAboveCount) <= 500) { "Too many addons above built-in Usenet" }
    require(providers.map { it.id }.distinct().size == providers.size)
    require(indexers.map { it.id }.distinct().size == indexers.size)
    providers.forEach { it.validateProvider() }
    indexers.forEach(validateIndexer)
    require(providers.filter { it.enabled }.sumOf { it.connections } <= 4096) { "Total connections exceed 4096" }
    require(minResolution in listOf(0, 480, 720, 1080, 2160))
    require(
        maxSizeGb in 0..1000 && maxAgeDays in 0..10000 &&
            (maxResults == 0 ||
                maxResults in 1..MAX_SEARCH_RESULTS) &&
            indexerResultsLimit in 0..MAX_FETCH_RESULTS,
    )
}
