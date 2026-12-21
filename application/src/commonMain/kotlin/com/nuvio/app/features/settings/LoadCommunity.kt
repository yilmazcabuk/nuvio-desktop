package com.nuvio.app.features.settings

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class SupportersResult(
    val supporters: List<CommunitySupporter>,
    val progress: DonationProgress?,
)

enum class CommunityError { NotConfigured, RequestFailed, Unavailable }

class CommunityRequestException(val reason: CommunityError) : Exception(reason.name)

data class CommunitySection<T>(
    val data: T? = null,
    val loading: Boolean = false,
    val error: CommunityError? = null,
)

/** One in-flight request per section. A failed optional donation lookup leaves the wall available. */
class LoadCommunity(
    private val contributors: suspend () -> List<CommunityContributor>,
    private val supporters: suspend () -> List<CommunitySupporter>,
    private val progress: suspend () -> DonationProgress?,
) {
    private val people = MutableStateFlow(CommunitySection<List<CommunityContributor>>())
    private val wall = MutableStateFlow(CommunitySection<SupportersResult>())
    val contributorsState = people.asStateFlow()
    val supportersState = wall.asStateFlow()

    suspend fun loadContributors(force: Boolean = false) = load(people, force) {
        contributors().sortedWith(
            compareByDescending<CommunityContributor> { it.totalContributions }.thenBy { it.login.lowercase() },
        )
    }

    suspend fun loadSupporters(force: Boolean = false) = load(wall, force) {
        val members = supporters().mapIndexed { index, supporter ->
            supporter.copy(key = "${supporter.key}#$index")
        }
        val goal = try {
            progress()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            null
        }
        SupportersResult(members, goal)
    }

    private suspend fun <T : Any> load(
        section: MutableStateFlow<CommunitySection<T>>,
        force: Boolean,
        fetch: suspend () -> T,
    ) {
        val before = section.value
        if (before.loading || (!force && before.data != null)) return
        if (!section.compareAndSet(before, before.copy(loading = true, error = null))) return
        section.value = try {
            CommunitySection(data = fetch())
        } catch (cancelled: CancellationException) {
            section.value = before
            throw cancelled
        } catch (failed: CommunityRequestException) {
            CommunitySection(error = failed.reason)
        } catch (_: Exception) {
            CommunitySection(error = CommunityError.Unavailable)
        }
    }
}
