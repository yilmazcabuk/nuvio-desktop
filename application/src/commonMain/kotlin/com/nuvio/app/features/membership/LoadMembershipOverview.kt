package com.nuvio.app.features.membership

import com.nuvio.app.core.auth.AuthState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class MembershipOverviewState(
    val overview: MembershipOverview? = null,
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val errorMessage: String? = null,
)

class LoadMembershipOverview(
    private val fetch: suspend () -> MembershipOverview,
    private val onFailure: (Exception) -> Unit,
) {
    private val _state = MutableStateFlow(MembershipOverviewState())
    val state: StateFlow<MembershipOverviewState> = _state.asStateFlow()
    private var currentUserId: String? = null

    suspend fun load(auth: AuthState) {
        if (auth is AuthState.Loading) {
            _state.value = MembershipOverviewState()
            return
        }

        val account = auth as? AuthState.Authenticated
        if (account == null || account.isAnonymous) {
            currentUserId = null
            _state.value = MembershipOverviewState(
                overview = MembershipOverview(),
                isLoading = false,
            )
            return
        }

        val previous = _state.value.overview.takeIf { currentUserId == account.userId }
        currentUserId = account.userId
        _state.value = MembershipOverviewState(
            overview = previous,
            isLoading = previous == null,
            isRefreshing = previous != null,
        )

        try {
            val overview = fetch()
            _state.value = MembershipOverviewState(
                overview = overview,
                isLoading = false,
            )
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            onFailure(error)
            _state.value = MembershipOverviewState(
                overview = previous,
                isLoading = false,
                errorMessage = error.message,
            )
        }
    }
}
