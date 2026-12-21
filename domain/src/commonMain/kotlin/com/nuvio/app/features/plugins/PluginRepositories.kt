package com.nuvio.app.features.plugins

import com.nuvio.app.features.addons.ensureManifestSuffix

fun normalizePluginManifestUrl(raw: String): String {
    val trimmed = raw.trim()
    require(trimmed.isNotEmpty())
    val url = when {
        trimmed.startsWith("http://") || trimmed.startsWith("https://") -> trimmed
        else -> "https://" + trimmed
    }
    return ensureManifestSuffix(url.substringBefore("#"))
}

fun PluginsUiState.restoreRepositories(incoming: List<PluginRepositoryItem>, now: Long): PluginsUiState {
    val next = incoming.distinctBy { it.manifestUrl }.map { repo ->
        val refresh = repo.enabled && shouldRefreshRepository(repo, scrapers, now)
        repo.copy(isRefreshing = refresh, errorMessage = if (refresh) null else repo.errorMessage)
    }
    val urls = next.mapTo(mutableSetOf(), PluginRepositoryItem::manifestUrl)
    return copy(repositories = next, scrapers = scrapers.filter { it.repositoryUrl in urls })
}

fun PluginsUiState.withScraperEnabled(id: String, enabled: Boolean): PluginsUiState =
    copy(scrapers = scrapers.map {
        if (it.id == id) it.copy(enabled = it.manifestEnabled && enabled) else it
    })

fun PluginsUiState.withoutRepository(url: String): PluginsUiState = copy(
    repositories = repositories.filterNot { it.manifestUrl == url },
    scrapers = scrapers.filterNot { it.repositoryUrl == url },
)

fun PluginsUiState.withRepository(
    repository: PluginRepositoryItem,
    loaded: List<PluginScraper>,
    installing: Boolean,
): PluginsUiState {
    val url = repository.manifestUrl
    val next = if (installing) repositories + repository else repositories.map { existing ->
        if (existing.manifestUrl == url) repository.copy(repoType = existing.repoType) else existing
    }
    return copy(repositories = next, scrapers = scrapers.filterNot { it.repositoryUrl == url } + loaded)
}
