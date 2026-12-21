package com.nuvio.app.features.details

suspend fun <T> resolveMetaFromManifests(
    requestedType: String,
    manifests: List<T>,
    fetchMeta: suspend (T) -> MetaDetails?,
): MetaDetails? {
    val isSeries = normalizeMoreLikeThisType(requestedType) == "series"
    var preferred: MetaDetails? = null
    for (manifest in manifests) {
        val meta = fetchMeta(manifest) ?: continue
        if (!isSeries) return meta
        val series = if (meta.type == "series") meta else meta.copy(type = "series")
        if (series.groupedEpisodesForDisplay().isEmpty()) {
            if (preferred == null) preferred = meta
            continue
        }
        return preferred?.withSeriesEpisodes(series) ?: series
    }
    return preferred
}
