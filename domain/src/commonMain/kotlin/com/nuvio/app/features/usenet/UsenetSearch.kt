package com.nuvio.app.features.usenet

/** The part of an indexer's configuration needed to schedule searches and rank results. */
interface UsenetSearchIndexer {
    val name: String
    val enabled: Boolean
    val priority: Int
}

/** Search each tier concurrently. Try the next tier only if no results were listed. */
fun <I : UsenetSearchIndexer> List<I>.searchTiers(fallback: Boolean): List<List<I>> {
    val enabled = filter { it.enabled }
    if (!fallback) return listOf(enabled)
    return enabled.groupBy { it.priority }.entries.sortedBy { it.key }.map { it.value }
}

/** Ranking samples identify indexers by name. Use their best configured priority, including ties. */
fun List<UsenetSearchIndexer>.previewPriorities(): Map<String, Int> =
    groupBy { it.name.lowercase() }.mapValues { (_, entries) -> entries.minOf { it.priority } }

/** Unplayable releases always sort last. The user's ordering applies inside each group. */
fun usenetOutcomeRank(failed: Boolean, available: Boolean, availableFirst: Boolean): Int = when {
    failed -> 2
    available && availableFirst -> 0
    else -> 1
}

/** The kind of content associated with an event. */
enum class ContentKind { MOVIE, SHOW }

/** Built-in search treats other titles as shows. Requests without a title type stay unclassified. */
fun contentKindOf(type: String?): ContentKind? = when {
    type.isNullOrBlank() -> null
    type.equals("movie", ignoreCase = true) -> ContentKind.MOVIE
    else -> ContentKind.SHOW
}
