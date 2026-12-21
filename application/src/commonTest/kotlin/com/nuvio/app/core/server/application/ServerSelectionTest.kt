package com.nuvio.app.core.server.application

import com.nuvio.app.core.network.ServerCapabilities
import com.nuvio.app.core.network.ServerConfiguration
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ServerSelectionTest {
    private val official = ServerConfiguration("https://official.example", "key", ServerCapabilities(true, true), false)
    private val custom = official.copy(
        backendUrl = "https://self.example", isCustom = true, publishableKey = "",
        discoveryVersion = 2, apiVersion = "v1",
    )

    private class Store(var stored: ServerConfiguration? = null) : ServerStore {
        var canWrite = true
        override fun loadCustom() = stored
        override fun saveCustom(server: ServerConfiguration): Boolean {
            if (canWrite) stored = server
            return canWrite
        }
        override fun useOfficial(): Boolean {
            if (canWrite) stored = null
            return canWrite
        }
    }

    @Test
    fun disabledOrUnsupportedServersDoNotReplaceTheOfficialSelection() {
        val store = Store(custom)
        val disabled = ServerSelection(store, official, allowCustom = false)
        assertEquals(official, disabled.active.value)
        assertFalse(disabled.saveCustom(custom))
        val unsupported = custom.copy(apiVersion = "unsupported")
        val active = ServerSelection(Store(unsupported), official, allowCustom = true)
        assertEquals(official, active.active.value)
        assertFalse(active.saveCustom(unsupported))
        assertTrue(active.saveCustom(custom))
        assertEquals(custom, active.active.value)
    }

    @Test
    fun switchClearsTheOldSessionAndRestartsOnlyAfterPersistence() = runTest {
        val store = Store(custom)
        val selection = ServerSelection(store, official, allowCustom = true)
        var allowClear = false
        val events = mutableListOf<ServerConfiguration>()
        val switch = SwitchServer(selection, object : ServerSession {
            override suspend fun clear(): Result<Unit> {
                events += selection.active.value
                return if (allowClear) Result.success(Unit) else Result.failure(IllegalStateException())
            }
            override suspend fun restart() {
                assertNull(store.stored)
                events += selection.active.value
            }
        })
        assertEquals(ServerSwitchFailure.SessionClear, switch(null))
        assertEquals(custom, store.stored)
        allowClear = true
        store.canWrite = false
        assertEquals(ServerSwitchFailure.Save, switch(null))
        assertEquals(custom, selection.active.value)
        store.canWrite = true
        assertNull(switch(null))
        assertEquals(listOf(custom, custom, custom, official), events)
    }

    @Test
    fun cancellationDuringRestartPropagates() = runTest {
        val selection = ServerSelection(Store(), official, allowCustom = true)
        val switch = SwitchServer(selection, object : ServerSession {
            override suspend fun clear() = Result.success(Unit)
            override suspend fun restart() = throw CancellationException("closed")
        })
        assertFailsWith<CancellationException> { switch(custom) }
        assertEquals(custom, selection.active.value)
    }
}
