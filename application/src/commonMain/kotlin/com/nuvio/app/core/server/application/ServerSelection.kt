package com.nuvio.app.core.server.application

import com.nuvio.app.core.network.ServerConfiguration
import com.nuvio.app.core.network.validationFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

interface ServerStore {
    fun loadCustom(): ServerConfiguration?
    fun saveCustom(server: ServerConfiguration): Boolean
    fun useOfficial(): Boolean
}

/** The selected server changes only after the choice is persisted. */
class ServerSelection(
    private val store: ServerStore,
    private val official: ServerConfiguration,
    private val allowCustom: Boolean,
) {
    private val selected = MutableStateFlow(
        if (allowCustom) store.loadCustom()?.takeIf { it.validationFailure() == null } ?: official else official,
    )
    val active = selected.asStateFlow()

    fun saveCustom(server: ServerConfiguration): Boolean {
        if (!allowCustom || server.validationFailure() != null || !store.saveCustom(server)) return false
        selected.value = server
        return true
    }

    fun useOfficial(): Boolean {
        if (!store.useOfficial()) return false
        selected.value = official
        return true
    }
}

enum class ServerSwitchFailure { SessionClear, Save, Restart }

interface ServerSession {
    suspend fun clear(): Result<Unit>
    suspend fun restart()
}

/** Clear credentials before activating a different backend. A null target selects the official server. */
class SwitchServer(private val selection: ServerSelection, private val session: ServerSession) {
    private val mutex = Mutex()

    suspend operator fun invoke(target: ServerConfiguration?): ServerSwitchFailure? = mutex.withLock {
        var stage = ServerSwitchFailure.SessionClear
        try {
            session.clear().getOrThrow()
            stage = ServerSwitchFailure.Save
            val saved = if (target == null) selection.useOfficial() else selection.saveCustom(target)
            if (!saved) return@withLock ServerSwitchFailure.Save
            stage = ServerSwitchFailure.Restart
            session.restart()
            null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            stage
        }
    }
}
