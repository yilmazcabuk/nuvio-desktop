package com.nuvio.app.features.plugins

import com.nuvio.app.features.addons.AddonRefreshJobs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

enum class PluginRepositoryIssue { EMPTY_URL, DUPLICATE, INSTALL_FAILED, REFRESH_FAILED }

class ManagePluginRepositories(
    private val scope: CoroutineScope,
    private val state: MutableStateFlow<PluginsUiState>,
    private val fetch: suspend (String, Map<String, PluginScraper>) -> Pair<PluginRepositoryItem, List<PluginScraper>>,
    private val message: suspend (PluginRepositoryIssue) -> String,
    private val persist: () -> Unit,
    private val push: () -> Unit,
) {
    private val refreshes = AddonRefreshJobs()

    fun cancelAll() = refreshes.cancelAll()

    fun restore(incoming: List<PluginRepositoryItem>, now: Long) {
        state.update { it.restoreRepositories(incoming, now) }
        persist()
        state.value.repositories.filter { it.isRefreshing }.forEach { refresh(it.manifestUrl, false) }
    }

    suspend fun install(rawUrl: String): AddPluginRepositoryResult {
        if (rawUrl.isBlank()) return AddPluginRepositoryResult.Error(message(PluginRepositoryIssue.EMPTY_URL))
        val url = normalizePluginManifestUrl(rawUrl)
        if (state.value.repositories.any { it.manifestUrl == url }) {
            return AddPluginRepositoryResult.Error(message(PluginRepositoryIssue.DUPLICATE))
        }
        return try {
            val (repo, scrapers) = fetch(url, state.value.scrapers.associateBy { it.id })
            currentCoroutineContext().ensureActive()
            state.update { it.withRepository(repo, scrapers, installing = true) }
            persist()
            push()
            AddPluginRepositoryResult.Success(repo)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Throwable) {
            AddPluginRepositoryResult.Error(error.message ?: message(PluginRepositoryIssue.INSTALL_FAILED))
        }
    }

    fun remove(url: String) {
        state.update { it.withoutRepository(url) }
        persist()
        push()
    }

    fun refreshDue(now: Long) {
        val current = state.value
        current.repositories.filter { shouldRefreshRepository(it, current.scrapers, now) }
            .forEach { refresh(it.manifestUrl, false) }
    }

    fun refreshAll() {
        state.value.repositories.forEach { refresh(it.manifestUrl, false) }
    }

    fun refresh(url: String, pushAfterRefresh: Boolean) {
        if (state.value.repositories.none { it.manifestUrl == url && it.enabled }) return
        if (refreshes.isActive(url)) return
        state.update { current ->
            current.copy(repositories = current.repositories.map {
                if (it.manifestUrl == url) it.copy(isRefreshing = true, errorMessage = null) else it
            })
        }
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val owner = currentCoroutineContext().job
            val result = runCatching { fetch(url, state.value.scrapers.associateBy { it.id }) }
            currentCoroutineContext().ensureActive()
            val failure = result.exceptionOrNull()?.let { it.message ?: message(PluginRepositoryIssue.REFRESH_FAILED) }
            state.update { current ->
                if (!refreshes.isCurrent(url, owner) ||
                    current.repositories.none { it.manifestUrl == url && it.enabled }
                ) return@update current
                result.fold(
                    onSuccess = { (repo, scrapers) -> current.withRepository(repo, scrapers, installing = false) },
                    onFailure = {
                        current.copy(repositories = current.repositories.map { repo ->
                            if (repo.manifestUrl == url) repo.copy(isRefreshing = false, errorMessage = failure) else repo
                        })
                    },
                )
            }
            if (refreshes.isCurrent(url, owner)) {
                persist()
                if (pushAfterRefresh) push()
            }
        }
        refreshes.start(url, job)
    }
}
