package com.nuvio.app.features.audiosync.asr

/** A null result means success. Only fall back when the optimized model actually failed. */
fun installSpeechModel(
    optimized: (() -> String?)?,
    fallback: () -> String?,
    onFallback: (String) -> Unit = {},
): String? {
    val firstFailure = if (optimized == null) null else optimized() ?: return null
    if (firstFailure != null) onFallback(firstFailure)
    val lastFailure = fallback() ?: return null
    return listOfNotNull(firstFailure, lastFailure).joinToString("; ")
}

/** Files already present count towards overall progress without being fetched again. */
fun <T> downloadMissingAssets(
    assets: List<T>,
    size: (T) -> Long,
    present: (T) -> Boolean,
    progress: (Float) -> Unit,
    fetch: (T, (Long) -> Unit) -> String?,
): String? {
    val total = assets.sumOf(size).coerceAtLeast(1L)
    var completed = 0L
    for (asset in assets) {
        if (!present(asset)) {
            val base = completed
            val failure = fetch(asset) { written ->
                progress(((base + written).toFloat() / total).coerceIn(0f, 1f))
            }
            if (failure != null) return failure
        }
        completed += size(asset)
    }
    return null
}
