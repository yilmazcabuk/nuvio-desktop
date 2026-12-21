package com.nuvio.app.features.auth

import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.ServerDiscoveryException
import com.nuvio.app.core.network.ServerDiscoveryFailure
import com.nuvio.app.core.server.application.ServerSwitchFailure
import com.nuvio.app.core.server.application.SwitchServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ServerConnectionUiState(
    val activeServer: ServerConfiguration,
    val isDiscovering: Boolean = false,
    val isSwitching: Boolean = false,
    val discoveredServer: ServerConfiguration? = null,
    val failure: ServerDiscoveryFailure? = null,
    val statusCode: Int? = null,
    val switchFailure: ServerSwitchFailure? = null,
)

internal class ServerConnectionController(
    private val scope: CoroutineScope,
    private val activeServer: StateFlow<ServerConfiguration>,
    private val discoverServer: suspend (String) -> Result<ServerConfiguration>,
    private val switchServer: SwitchServer,
) {
    private val _state = MutableStateFlow(ServerConnectionUiState(activeServer.value))
    val state: StateFlow<ServerConnectionUiState> = _state.asStateFlow()
    private var discoveryJob: Job? = null

    fun discover(url: String) {
        if (_state.value.isDiscovering || _state.value.isSwitching) return
        discoveryJob?.cancel()
        discoveryJob = scope.launch {
            _state.update {
                it.copy(
                    isDiscovering = true,
                    discoveredServer = null,
                    failure = null,
                    statusCode = null,
                    switchFailure = null,
                )
            }
            discoverServer(url).fold(
                onSuccess = { server ->
                    _state.update { it.copy(isDiscovering = false, discoveredServer = server) }
                },
                onFailure = { error ->
                    val discoveryError = error as? ServerDiscoveryException
                    _state.update {
                        it.copy(
                            isDiscovering = false,
                            failure = discoveryError?.failure ?: ServerDiscoveryFailure.ConnectionFailed,
                            statusCode = discoveryError?.statusCode,
                        )
                    }
                },
            )
        }
    }

    fun connectDiscovered() {
        val server = _state.value.discoveredServer ?: return
        connect(server)
    }

    fun useOfficial() {
        if (!_state.value.activeServer.isCustom) return
        connect(null)
    }

    fun resetDiscovery() {
        if (_state.value.isSwitching) return
        discoveryJob?.cancel()
        discoveryJob = null
        _state.update {
            it.copy(
                isDiscovering = false,
                discoveredServer = null,
                failure = null,
                statusCode = null,
                switchFailure = null,
            )
        }
    }

    private fun connect(target: ServerConfiguration?) {
        if (_state.value.isSwitching) return
        _state.update { it.copy(isSwitching = true, failure = null, switchFailure = null) }
        scope.launch {
            val failure = try {
                switchServer(target)
            } catch (cancelled: CancellationException) {
                _state.update { it.copy(activeServer = activeServer.value, isSwitching = false) }
                throw cancelled
            }
            if (failure == null) {
                _state.value = ServerConnectionUiState(activeServer.value)
            } else {
                _state.update { it.copy(activeServer = activeServer.value, isSwitching = false, switchFailure = failure) }
            }
        }
    }
}
