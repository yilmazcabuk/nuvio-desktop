package com.nuvio.app.core.network

const val DefaultRetryDelayMs = 1_000L
const val MaximumFallbackDelayMs = 30_000L
const val MaximumJitterMs = 1_000L

fun isRetryableBackendResponse(statusCode: Int): Boolean =
    statusCode == 429 || statusCode == 503

fun shouldApplyBackendCooldown(statusCode: Int, retryAfterHeader: String?): Boolean =
    statusCode == 429 || (statusCode == 503 && !retryAfterHeader.isNullOrBlank())

fun isSafeBackendRetryRequest(method: String, encodedPath: String): Boolean {
    if (method.equals("GET", ignoreCase = true) || method.equals("HEAD", ignoreCase = true)) return true
    if (!method.equals("POST", ignoreCase = true)) return false

    val rpcName = encodedPath.substringAfter("/rpc/", missingDelimiterValue = "")
        .substringBefore('/')
        .substringBefore('?')
    return rpcName.startsWith("sync_pull_") ||
        rpcName.startsWith("sync_get_") ||
        rpcName in safeReadRpcNames
}

fun retryAfterDelay(
    retryAfterHeader: String?,
    nowEpochMs: Long,
    fallbackDelayMs: Long = DefaultRetryDelayMs,
    parseDate: (String) -> Long? = { null },
): Long {
    val value = retryAfterHeader?.trim().orEmpty()
    val secondsDelay = value.toLongOrNull()
        ?.coerceAtLeast(0L)
        ?.let { seconds -> saturatedMultiply(seconds, 1_000L) }
    val dateDelay = if (secondsDelay == null && value.isNotEmpty()) {
        runCatching { parseDate(value)?.minus(nowEpochMs) }
            .getOrNull()
            ?.coerceAtLeast(0L)
    } else {
        null
    }
    return secondsDelay ?: dateDelay ?: fallbackDelayMs.coerceAtLeast(0L)
}

fun retryDelayWithJitter(
    retryCount: Int,
    retryAfterHeader: String?,
    nowEpochMs: Long,
    jitterMs: Long,
    parseDate: (String) -> Long? = { null },
): Long {
    val exponentialDelay = (DefaultRetryDelayMs shl retryCount.coerceIn(0, 5))
        .coerceAtMost(MaximumFallbackDelayMs)
    val retryDelay = retryAfterDelay(
        parseDate = parseDate,
        retryAfterHeader = retryAfterHeader,
        nowEpochMs = nowEpochMs,
        fallbackDelayMs = exponentialDelay,
    )
    return saturatedAdd(retryDelay, jitterMs.coerceIn(0L, MaximumJitterMs))
}

fun saturatedAdd(left: Long, right: Long): Long =
    if (right > 0L && left > Long.MAX_VALUE - right) Long.MAX_VALUE else left + right

private fun saturatedMultiply(left: Long, right: Long): Long =
    if (left > Long.MAX_VALUE / right) Long.MAX_VALUE else left * right

private val safeReadRpcNames = setOf(
    "get_avatar_catalog",
    "get_member_profile_avatar_catalog",
    "get_member_profile_background_catalog",
    "get_my_member_access",
    "get_my_membership_overview",
    "get_sync_code",
    "get_sync_overview",
    "get_sync_owner",
)
