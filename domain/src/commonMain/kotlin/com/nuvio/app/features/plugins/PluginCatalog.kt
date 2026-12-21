package com.nuvio.app.features.plugins

const val PLUGIN_REPOSITORY_REFRESH_INTERVAL_MS = 6 * 60 * 60 * 1_000L

fun isPluginRepositoryRefreshDue(
    lastUpdatedEpochMs: Long,
    nowEpochMs: Long,
): Boolean = lastUpdatedEpochMs <= 0L ||
    nowEpochMs - lastUpdatedEpochMs >= PLUGIN_REPOSITORY_REFRESH_INTERVAL_MS

data class PluginRepositoryItem(
    val manifestUrl: String,
    val name: String,
    val description: String? = null,
    val version: String? = null,
    val scraperCount: Int = 0,
    val lastUpdated: Long = 0L,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
    val enabled: Boolean = true,
    val repoType: String? = null,
)

data class PluginScraper(
    val id: String,
    val repositoryUrl: String,
    val name: String,
    val description: String,
    val version: String,
    val filename: String,
    val supportedTypes: List<String>,
    val enabled: Boolean,
    val manifestEnabled: Boolean,
    val hasSettings: Boolean = false,
    val logo: String? = null,
    val contentLanguage: List<String> = emptyList(),
    val formats: List<String>? = null,
    val code: String,
) {
    fun supportsType(type: String): Boolean {
        val normalizedType = normalizePluginType(type)
        return supportedTypes.map { normalizePluginType(it) }.contains(normalizedType)
    }
}

data class PluginsUiState(
    val pluginsEnabled: Boolean = true,
    val groupStreamsByRepository: Boolean = false,
    val repositories: List<PluginRepositoryItem> = emptyList(),
    val scrapers: List<PluginScraper> = emptyList(),
)

interface ScraperDefinition {
    val id: String
    val enabled: Boolean
    val filename: String
    val supportedPlatforms: List<String>?
    val disabledPlatforms: List<String>?
}

fun PluginsUiState.enabledScrapers(type: String): List<PluginScraper> {
    if (!pluginsEnabled) return emptyList()
    val enabledUrls = repositories.filter { it.enabled }.mapTo(mutableSetOf()) { it.manifestUrl }
    return scrapers.filter { it.repositoryUrl in enabledUrls && it.enabled && it.supportsType(type) }
}

fun ScraperDefinition.supportsPlatform(tags: Set<String>): Boolean {
    val platformTags = tags.map { it.lowercase() }.toSet()
    val supported = supportedPlatforms?.map { it.lowercase() }?.toSet().orEmpty()
    val disabled = disabledPlatforms?.map { it.lowercase() }?.toSet().orEmpty()
    if (supported.isNotEmpty() && platformTags.none { it in supported }) return false
    if (platformTags.any { it in disabled }) return false
    return true
}

fun shouldRefreshRepository(
    repository: PluginRepositoryItem,
    scrapers: List<PluginScraper>,
    nowEpochMs: Long,
): Boolean = isPluginRepositoryRefreshDue(repository.lastUpdated, nowEpochMs) ||
    scrapers.count { scraper -> scraper.repositoryUrl == repository.manifestUrl } < repository.scraperCount
