package com.nuvio.app.features.streams

import kotlinx.coroutines.CancellationException

suspend fun importStreamBadges(
    url: String,
    rules: StreamBadgeRules,
    load: suspend (String) -> StreamBadgeImport,
    save: (StreamBadgeRules) -> Unit,
    describe: suspend (BadgeSourceIssue) -> String,
    defaultError: suspend () -> String,
): StreamBadgeImportResult {
    val normalized = url.trim()
    val current = rules.normalized()
    current.sourceIssue(normalized)?.let { return StreamBadgeImportResult.Error(describe(it)) }
    return try {
        val next = current.upsert(load(normalized), activate = true)
        save(next)
        StreamBadgeImportResult.Success(next)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        StreamBadgeImportResult.Error(error.message ?: defaultError())
    }
}
