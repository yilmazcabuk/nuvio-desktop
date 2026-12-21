package com.nuvio.app.features.auth

import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.server.application.ServerSelection
import com.nuvio.app.core.server.application.ServerSession
import com.nuvio.app.core.server.application.ServerStore
import com.nuvio.app.core.server.application.ServerSwitchFailure
import com.nuvio.app.core.server.application.SwitchServer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ServerConnectionControllerTest {
    private val official = ServerConfiguration("https://official.example", "key", ServerCapabilities(true, true), false)
    private val custom = official.copy(backendUrl = "https://local.example", isCustom = true)

    private fun CoroutineScope.controller(
        save: () -> Boolean = { true },
        restart: suspend () -> Unit = {},
    ): ServerConnectionController {
        val store = object : ServerStore {
            override fun loadCustom() = custom
            override fun saveCustom(server: ServerConfiguration) = true
            override fun useOfficial() = save()
        }
        val selection = ServerSelection(store, official, allowCustom = true)
        val session = object : ServerSession {
            override suspend fun clear() = Result.success(Unit)
            override suspend fun restart() = restart.invoke()
        }
        return ServerConnectionController(
            this, selection.active, { Result.success(custom) }, SwitchServer(selection, session),
        )
    }

    @Test
    fun restartFailureShowsTheNewlyPersistedServer() = runTest {
        val controller = controller { error("restart failed") }
        controller.useOfficial()
        testScheduler.advanceUntilIdle()
        val state = controller.state.value
        assertFalse(state.isSwitching)
        assertEquals(official, state.activeServer)
        assertEquals(ServerSwitchFailure.Restart, state.switchFailure)
    }

    @Test
    fun cancelledRestartReleasesTheSwitchAndKeepsTheSelectedServer() = runTest {
        val controller = controller { throw CancellationException("closed") }
        controller.useOfficial()
        testScheduler.advanceUntilIdle()
        val state = controller.state.value
        assertFalse(state.isSwitching)
        assertEquals(official, state.activeServer)
    }

    @Test
    fun storageExceptionLeavesTheOldServerSelected() = runTest {
        val controller = controller(save = { error("disk full") })
        controller.useOfficial()
        testScheduler.advanceUntilIdle()
        val state = controller.state.value
        assertEquals(custom, state.activeServer)
        assertEquals(ServerSwitchFailure.Save, state.switchFailure)
    }
}
