package com.nuvio.app.features.servers

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AccessServers(
    private val directory: ServerDirectory,
    private val readSession: (String) -> ServerSession?,
    private val generation: () -> Long,
    private val currentProfile: () -> Int?,
    private val setFailure: (String, ServerFailure?) -> Unit,
    private val replaceToken: (Int, ServerConnection, String, String) -> Boolean,
) {
    private val mutex = Mutex()
    private val renewals = mutableMapOf<String, Mutex>()

    suspend fun <T> call(
        connectionId: String,
        block: suspend (ServerProvider, ServerSession) -> T,
    ): T {
        val startedGeneration = generation()
        val connection = directory.connection(connectionId) ?: throw ServerException(ServerFailure.NOT_FOUND)
        if (!connection.enabled) throw ServerException(ServerFailure.UNREACHABLE)
        val session = readSession(connectionId) ?: throw ServerException(ServerFailure.AUTH_REQUIRED)
        val provider = directory.provider(session.connection) ?: throw ServerException(ServerFailure.UNSUPPORTED)
        return try {
            execute(provider, session, block).also {
                if (startedGeneration != generation()) throw CancellationException("Server scope changed")
                setFailure(connectionId, null)
            }
        } catch (error: ServerException) {
            if (startedGeneration == generation() &&
                (error.failure == ServerFailure.AUTH_REQUIRED || error.failure == ServerFailure.UNREACHABLE)
            ) {
                setFailure(connectionId, error.failure)
            }
            throw error
        }
    }

    /**
     * For a play already running: renews like [call], but carries on when the server list changes, uses [started]
     * when its connection is gone, and leaves the connection's failure state alone.
     */
    suspend fun <T> callForPlayback(
        started: ServerSession,
        block: suspend (ServerProvider, ServerSession) -> T,
    ): T {
        val session = readSession(started.connection.id) ?: started
        val provider = directory.provider(session.connection) ?: throw ServerException(ServerFailure.UNSUPPORTED)
        return execute(provider, session, block)
    }

    private suspend fun <T> execute(
        provider: ServerProvider,
        session: ServerSession,
        block: suspend (ServerProvider, ServerSession) -> T,
    ): T = callWithRenewal(
        session = session,
        renewalDue = provider.renewalDue(session),
        renew = { current, failure -> renewed(provider, current, failure) },
        call = { block(provider, it) },
    )

    /** One renewal at a time per connection: a call that waited gets the token the first one saved. */
    private suspend fun renewed(provider: ServerProvider, session: ServerSession, failure: ServerException?): ServerSession? {
        val connectionId = session.connection.id
        val renewal = mutex.withLock { renewals.getOrPut(connectionId) { Mutex() } }
        return renewal.withLock {
            val latest = readSession(connectionId) ?: return@withLock null
            if (latest.token != session.token) return@withLock latest
            val profileId = currentProfile() ?: return@withLock null
            val token = provider.renewToken(latest, failure) ?: return@withLock null
            if (!replaceToken(profileId, latest.connection, latest.token, token)) return@withLock null
            ServerSession(latest.connection, token)
        }
    }
}
