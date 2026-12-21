package com.nuvio.app.features.debrid

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

data class LocalDebridCachedItem(
    val name: String?,
    val size: Long?,
)

/**
 * TorBox matches hashes through its alternative-hash index and answers with the
 * canonical hash as key, so an alias hit would otherwise read as a cache miss.
 */
suspend fun resolveTorboxAliasMatches(
    cached: Map<String, LocalDebridCachedItem>,
    requestedHashes: List<String>,
    fetchCached: suspend (String) -> Map<String, LocalDebridCachedItem>? = { null },
): Map<String, LocalDebridCachedItem> {
    if (cached.keys.all { it in requestedHashes }) return cached
    // One requested hash: every returned entry can only be its match.
    if (requestedHashes.size == 1) {
        val item = cached.values.firstOrNull() ?: return cached
        return mapOf(requestedHashes.single() to item)
    }
    val resolved = cached.toMutableMap()
    val matches = coroutineScope {
        requestedHashes
            .filter { it !in resolved }
            .map { hash ->
                async {
                    val item = try {
                        fetchCached(hash)?.values?.firstOrNull()
                    } catch (error: CancellationException) {
                        throw error
                    } catch (_: Exception) {
                        null
                    }
                    hash to item
                }
            }
            .awaitAll()
    }
    matches.forEach { (hash, item) ->
        if (item != null) resolved[hash] = item
    }
    return resolved
}
