package com.nuvio.app.features.downloads

data class DownloadRange(val start: Long, val end: Long, val total: Long?)

private val downloadRangePattern = Regex("""bytes (\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE)

fun parseDownloadRange(header: String?, strictUnit: Boolean = false): DownloadRange? {
    val value = header?.trim() ?: return null
    if (strictUnit && !value.startsWith("bytes ")) return null
    val (first, last, size) = downloadRangePattern.matchEntire(value)?.destructured ?: return null
    val start = first.toLongOrNull() ?: return null
    val end = last.toLongOrNull() ?: return null
    val total = size.toLongOrNull()
    if (size != "*" && total == null) return null
    if (end < start || (total != null && end >= total)) return null
    return DownloadRange(start, end, total)
}

fun parseContentRangeTotal(header: String?): Long? =
    header?.substringAfterLast('/', "")?.trim()?.toLongOrNull()?.takeIf { it > 0 }

data class DownloadResume(val start: Long, val total: Long?) {
    val append: Boolean get() = start > 0
}

fun resolveDownloadResume(
    requestedOffset: Long,
    status: Int,
    contentRange: String?,
    contentLength: Long?,
): DownloadResume {
    val start = if (status == 206 && requestedOffset > 0) requestedOffset else 0L
    val total = parseContentRangeTotal(contentRange) ?: contentLength?.takeIf { it > 0 }?.let { start + it }
    return DownloadResume(start, total)
}

fun isTransientDownloadStatus(status: Int): Boolean =
    status == 408 || status == 429 || status in 500..599

/** The first failure after progress starts a fresh retry budget. */
class DownloadRetryBudget {
    private var failures = 0

    fun nextDelayMs(madeProgress: Boolean): Long? {
        failures = if (madeProgress) 1 else failures + 1
        if (failures > 10) return null
        return (1_000L shl failures.coerceAtMost(5)).coerceAtMost(30_000L)
    }
}
